package eth.serotine.data.traffic

import eth.serotine.domain.model.AppService
import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.TrafficSource
import eth.serotine.domain.repository.TrafficCounterReads
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The bytes of the app's own connections outside the engine, as their adapters [add] them: the text
 * of WalletConnect's relay frames and CoW's request and response bodies, UTF-8 encoded. Headers,
 * WebSocket framing, TLS and TCP are not counted, so the figures are a floor. One for the process,
 * for its life: the counters only grow. Safe to call from any thread.
 */
class AppTrafficCounters : TrafficCounterReads {

    private val counts = MutableStateFlow<Map<TrafficSource, ByteCount>>(emptyMap())

    /** Counts [received] and [sent] bytes of [service]'s. */
    fun add(service: AppService, received: Long = 0, sent: Long = 0) {
        if (received <= 0 && sent <= 0) return
        val source = TrafficSource.App(service)
        val moved = ByteCount(received.coerceAtLeast(0), sent.coerceAtLeast(0))
        counts.update { it + (source to ((it[source] ?: ByteCount.ZERO) + moved)) }
    }

    override suspend fun read(): Map<TrafficSource, ByteCount> = counts.value
}

/** The bytes [text] takes on the wire as UTF-8. */
internal fun utf8Size(text: String): Long = text.encodeToByteArray().size.toLong()
