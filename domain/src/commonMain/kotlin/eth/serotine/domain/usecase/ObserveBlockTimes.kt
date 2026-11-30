package eth.serotine.domain.usecase

import eth.serotine.domain.model.BlockRef
import eth.serotine.domain.model.Network
import eth.serotine.domain.repository.BlockTimes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * When the blocks an account's Activity cannot date yet were produced, from their verified headers ([BlockTimes]):
 * what moves a row from "Date not available" to its day once its block's time is known.
 */
class ObserveBlockTimes(
    private val times: BlockTimes,
    /** How long a block no header dated now waits before it is asked again, while nothing new is asked. */
    private val retryEvery: Duration = 30.seconds,
) {
    /**
     * The verified times (unix seconds) of the blocks of [network] that [wanted] names, as they are learned, starting
     * with none. Each block is asked once its turn comes, one at a time, the newest first (the rows at the top of
     * the list): the adapter reads each header once and keeps it, and backs off a block it could not read. A new
     * set from [wanted] is taken up after the block being asked; while some of it has no time, it is asked again
     * every [retryEvery] (the light client may have synced meanwhile). A time learned stays in the map, whatever
     * [wanted] says later.
     */
    operator fun invoke(network: Network, wanted: Flow<Set<BlockRef>>): Flow<Map<BlockRef, Long>> = channelFlow {
        val latest = MutableStateFlow<Set<BlockRef>>(emptySet())
        launch { wanted.collect { latest.value = it } }
        val known = HashMap<BlockRef, Long>()
        send(emptyMap())
        while (true) {
            val asked = latest.value
            var learned = false
            var sentAt = TimeSource.Monotonic.markNow()
            for (block in asked.filterNot { it in known }.sortedByDescending { it.number }) {
                // A block no longer wanted is not read for nothing.
                if (block !in latest.value) continue
                val time = times.timeOf(network, block.number, block.hash) ?: continue
                known[block] = time
                learned = true
                // Many answers kept from before come at once: they are drawn together, not one render each.
                if (sentAt.elapsedNow() >= BATCH) {
                    send(known.toMap())
                    learned = false
                    sentAt = TimeSource.Monotonic.markNow()
                }
            }
            if (learned) send(known.toMap())
            if (latest.value != asked) continue
            if (asked.any { it !in known }) {
                withTimeoutOrNull(retryEvery) { latest.first { it != asked } }
            } else {
                latest.first { it != asked }
            }
        }
    }

    private companion object {
        /** How long answers are gathered before they are drawn. */
        val BATCH = 300.milliseconds
    }
}
