package eth.serotine.domain.usecase

import eth.serotine.domain.model.BlockRef
import eth.serotine.domain.model.Network
import eth.serotine.domain.repository.BlockTimes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * When the blocks an account's Activity cannot date yet were produced, from their verified headers ([BlockTimes]):
 * what moves a row from "Date not available" to its day once its block's time is known.
 */
class ObserveBlockTimes(
    private val times: BlockTimes,
    /**
     * Whether the heavy downloads may run now (`.claude/rules/data-sources.md`: they wait off a metered connection
     * unless the user allows it): while they may not, only the times kept from earlier reads are given, and no
     * header is read. Null: headers are always read.
     */
    private val heavyDownloads: ObserveHeavyDownloads? = null,
    /** How long a block no header dated now waits before it is asked again, while nothing new is asked. */
    private val retryEvery: Duration = 30.seconds,
    /** How long the times learned are gathered before they are given again: many come at once from what is kept. */
    private val batch: Duration = 300.milliseconds,
) {
    /**
     * The verified times (unix seconds) of the blocks of [network] that [wanted] names, as they are learned, starting
     * with none. The blocks are asked one at a time, the newest first (the rows at the top of the list): the adapter
     * reads each header once and keeps it, and backs off a block it could not read. A new set from [wanted], or the
     * heavy downloads allowed again, is taken up as soon as the block being asked answers; while some of the set has
     * no time, it is asked again every [retryEvery] (the light client may have synced meanwhile). The times learned
     * are given at once, then at most once per [batch]. A time learned stays in the map, whatever [wanted] says later.
     */
    operator fun invoke(network: Network, wanted: Flow<Set<BlockRef>>): Flow<Map<BlockRef, Long>> = channelFlow {
        val asked = MutableStateFlow(Asked(emptySet(), mayRead = heavyDownloads == null))
        launch { wanted.collect { blocks -> asked.update { it.copy(blocks = blocks) } } }
        heavyDownloads?.let { heavy ->
            launch { heavy().collect { downloads -> asked.update { it.copy(mayRead = downloads.mayRun) } } }
        }
        val learned = MutableStateFlow<Map<BlockRef, Long>>(emptyMap())
        // Given at once, then the newest after each pause: never more often than once per batch, never later.
        launch {
            learned.collect {
                send(it)
                delay(batch)
            }
        }
        val known = HashMap<BlockRef, Long>()
        while (true) {
            val now = asked.value
            for (block in now.blocks.filterNot { it in known }.sortedByDescending { it.number }) {
                // A new set, or the heavy downloads allowed again: the newest of it first.
                if (asked.value != now) break
                val time = times.timeOf(network, block.number, block.hash, now.mayRead) ?: continue
                known[block] = time
                learned.value = known.toMap()
            }
            if (asked.value != now) continue
            // A block with no time is asked again after a while, only when its header may be read meanwhile.
            if (now.mayRead && now.blocks.any { it !in known }) {
                withTimeoutOrNull(retryEvery) { asked.first { it != now } }
            } else {
                asked.first { it != now }
            }
        }
    }

    /** What is asked: the [blocks], and whether their headers [mayRead] now. */
    private data class Asked(val blocks: Set<BlockRef>, val mayRead: Boolean)
}
