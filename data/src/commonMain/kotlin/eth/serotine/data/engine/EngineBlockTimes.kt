package eth.serotine.data.engine

import eth.serotine.domain.model.Network
import eth.serotine.domain.repository.BlockTimes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * [BlockTimes] over the engine, for [served]: a block's time is its header's `timestamp`, read with the engine's
 * verified `getBlockByNumber` without its transactions ([VerifiedChain.blockByNumber]), as [FinalizedTimes] reads
 * the finalized block's.
 *
 * - **Only the block asked for.** A header counts only when its `number` is the block asked, and, given a hash, its
 *   `hash` is that hash too: a block a reorganisation replaced is never dated by its sibling. Asked without a hash,
 *   only a block the beacon chain had finalized when it was read is dated. Anything else is no answer, and backed
 *   off like a failed read.
 * - **Read once, kept.** Each header of the block asked (its `number` that block) is kept with its hash and time in
 *   [kept] (a [BlockTimesFile]; in memory only without one), whichever hash was asked: it is the verified block at
 *   that number, which dates the other rows of that block at once. A block is read once ever.
 * - **Backed off.** A block and hash whose read gave no time are not read again for [retryAfter], doubled at each
 *   failure up to [longestRetry]: a header the engine cannot serve (a pre-merge Gnosis block, for one) does not cost
 *   every Activity a read, and a row naming a block a reorganisation replaced does not hold back that number's
 *   other rows.
 * - **One read at a time, only while the light client is synced and awake, and only when the caller lets it read**
 *   (`mayRead`): otherwise nothing is read, and nothing is backed off. A kept answer never waits for a read. Reads
 *   block on [dispatcher], bounded by the engine.
 */
class EngineBlockTimes internal constructor(
    private val served: Network,
    private val chain: VerifiedChain,
    private val dispatcher: CoroutineDispatcher,
    private val kept: BlockTimesFile? = null,
    private val retryAfter: Duration = 1.minutes,
    private val longestRetry: Duration = 30.minutes,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : BlockTimes {

    /** What is known: each header kept, and each block and hash whose read gave no time. Under [state]. */
    private val state = Mutex()
    private var had: MutableMap<Long, KeptHeader>? = null
    private val failed = HashMap<Pair<Long, String?>, Failure>()

    /** Held for each read of the engine: one at a time. */
    private val reading = Mutex()

    override suspend fun timeOf(network: Network, block: Long, blockHash: String?, mayRead: Boolean): Long? {
        if (network != served || block < 0) return null
        if (blockHash != null && !HASH.matches(blockHash)) return null
        known(block, blockHash)?.let { return it.timestamp }
        if (!mayRead || backedOff(block, blockHash)) return null
        return reading.withLock {
            // Read meanwhile by another caller, or failed: not read again.
            known(block, blockHash)?.let { return@withLock it.timestamp }
            if (backedOff(block, blockHash)) return@withLock null
            // Kept, once read, whatever becomes of the caller: a read is not made twice.
            withContext(NonCancellable) { read(block, blockHash) }
        }
    }

    /** [block]'s header as kept, when it may answer for [blockHash]. */
    private suspend fun known(block: Long, blockHash: String?): KeptHeader? = state.withLock {
        val headers = had ?: (kept?.read()?.toMutableMap() ?: HashMap()).also { had = it }
        headers[block]?.takeIf { it.answers(blockHash) }
    }

    /** Whether this header may answer for a block asked with [blockHash]: that very block, or, with none, final. */
    private fun KeptHeader.answers(blockHash: String?): Boolean = if (blockHash == null) final else hash == blockHash

    /** Whether [block], asked with [blockHash], gave no time too recently to read it again. */
    private suspend fun backedOff(block: Long, blockHash: String?): Boolean =
        state.withLock { failed[block to blockHash]?.waiting() == true }

    /**
     * Reads [block]'s header, under [reading]: its time when it answers for [blockHash], null otherwise. A header of
     * [block] is the verified block at that number, so it is kept whichever hash was asked: it dates that block's
     * other rows at once. A header that answers nothing for [blockHash] (another block's, a sibling of the one asked,
     * one not final asked without a hash) or no header backs that question off, and only that one.
     */
    private suspend fun read(block: Long, blockHash: String?): Long? {
        val snapshot = chain.snapshot() as? EngineSnapshot.Running ?: return null
        if (snapshot.phase != EngineSnapshot.Phase.SYNCED || snapshot.paused) return null
        val header = withContext(dispatcher) {
            try {
                blockHeaderOf(chain.blockByNumber(block))
            } catch (e: Throwable) {
                // Throwable: the read crosses JNA. An engine that fails, or a CancellationException its own code
                // throws, is no answer.
                null
            }
        }?.takeIf { it.number == block }
        val answer = header?.let { KeptHeader(it.hash, it.timestamp, final = block <= snapshot.finalizedBlock) }
        if (answer != null) {
            state.withLock { had?.set(block, answer) }
            kept?.keep(block, answer)
        }
        val time = answer?.takeIf { it.answers(blockHash) }?.timestamp
        state.withLock {
            val key = block to blockHash
            if (time == null) {
                failed[key] = Failure(failed[key]?.times?.plus(1) ?: 1, timeSource.markNow())
            } else {
                failed -= key
            }
        }
        return time
    }

    /** A block's reads that failed: how many [times] in a row, the last [at]. */
    private inner class Failure(val times: Int, val at: TimeMark) {
        /** Whether it is still too early to read the block again. */
        fun waiting(): Boolean {
            val wait = (1 until times).fold(retryAfter) { wait, _ -> minOf(wait * 2, longestRetry) }
            return at.elapsedNow() < wait
        }
    }

    private companion object {
        val HASH = Regex("^0x[0-9a-f]{64}$")
    }
}

/**
 * A block's header as kept: its [hash] (`0x` and 64 lower-case hex digits), its [timestamp] (unix seconds), and
 * whether the beacon chain had [final]ized it when it was read.
 */
internal data class KeptHeader(val hash: String, val timestamp: Long, val final: Boolean)

/** What a header says of itself: its [number], its [hash] and its [timestamp]. */
internal data class BlockHeader(val number: Long, val hash: String, val timestamp: Long)

/**
 * The block object in [json] (the engine's `getBlockByNumber`), its number, hash (lower-cased) and timestamp; null
 * for anything that is not one, a missing or malformed field included.
 */
internal fun blockHeaderOf(json: String?): BlockHeader? {
    if (json == null) return null
    val header = try {
        Json.parseToJsonElement(json) as? JsonObject
    } catch (e: SerializationException) {
        null
    } ?: return null
    fun text(key: String): String? = (header[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    fun quantity(key: String): Long? =
        text(key)?.removePrefix("0x")?.takeIf { it.isNotEmpty() && it.length <= 15 }?.toLongOrNull(16)
    val number = quantity("number") ?: return null
    val timestamp = quantity("timestamp") ?: return null
    val hash = text("hash")?.lowercase()?.takeIf { it.length == 66 && it.startsWith("0x") } ?: return null
    if (hash.drop(2).any { it !in '0'..'9' && it !in 'a'..'f' }) return null
    return BlockHeader(number, hash, timestamp)
}
