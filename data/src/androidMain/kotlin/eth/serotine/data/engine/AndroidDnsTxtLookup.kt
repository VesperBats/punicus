package eth.serotine.data.engine

import android.annotation.SuppressLint
import android.net.DnsResolver
import android.os.CancellationSignal
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * DNS TXT lookups for the engine's EIP-1459 peer discovery, which the host supplies to
 * [MyotisHost.start] (docs/guides/android-library.md in Myotis): through the system's own resolver on
 * the active network, so Private DNS, a VPN's DNS and per-app network rules apply. No other resolver
 * is ever asked. Blocking, called on the engine's threads, several at a time; holds no state.
 */
class AndroidDnsTxtLookup : (String) -> List<String> {

    /** The TXT records at [name], empty when it has none; an [IOException] when the resolver did not say. */
    override fun invoke(name: String): List<String> {
        val cancel = CancellationSignal()
        val answer = CompletableFuture<List<String>>()
        query(name, cancel, answer)
        return try {
            // The platform's own DNS timeout ends a lookup; this catches a callback that never comes.
            answer.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            cancel.cancel()
            throw IOException("the TXT lookup of $name timed out", e)
        } catch (e: ExecutionException) {
            throw IOException("the TXT lookup of $name failed: ${e.cause?.message}", e)
        } catch (e: InterruptedException) {
            cancel.cancel()
            Thread.currentThread().interrupt()
            throw IOException("the TXT lookup of $name was interrupted", e)
        }
    }

    // WrongConstant: the platform names only the A and AAAA types; rawQuery takes any IANA number.
    @SuppressLint("WrongConstant")
    private fun query(name: String, cancel: CancellationSignal, answer: CompletableFuture<List<String>>) {
        val callback = object : DnsResolver.Callback<ByteArray> {
            override fun onAnswer(message: ByteArray, rcode: Int) {
                when {
                    DnsTxtMessage.truncated(message) -> answer.completeExceptionally(IOException("a truncated answer"))
                    rcode == RCODE_NO_ERROR -> answer.complete(DnsTxtMessage.records(message))
                    rcode == RCODE_NO_SUCH_NAME -> answer.complete(emptyList())
                    else -> answer.completeExceptionally(IOException("rcode $rcode"))
                }
            }

            override fun onError(error: DnsResolver.DnsException) {
                answer.completeExceptionally(error)
            }
        }
        try {
            DnsResolver.getInstance().rawQuery(
                null, // the active network
                name,
                DnsResolver.CLASS_IN,
                DnsTxtMessage.TYPE_TXT,
                DnsResolver.FLAG_NO_CACHE_LOOKUP,
                Runnable::run, // the callback only reads one message
                cancel,
                callback,
            )
        } catch (e: RuntimeException) {
            answer.completeExceptionally(e)
        }
    }

    private companion object {
        /** Under the 10 s the engine waits for a walk to end when it shuts down. */
        const val TIMEOUT_SECONDS = 8L
        const val RCODE_NO_ERROR = 0
        const val RCODE_NO_SUCH_NAME = 3
    }
}
