package eth.serotine.data.engine

import eth.serotine.domain.model.Address
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * [inner] with the time of a head it reports without one: [EngineSnapshot.Running.headTimestamp] null, and the
 * light client's own head in [EngineSnapshot.Running.ownHead].
 *
 * While the engine reads Ethereum from Swarm, the head of its status is the block `latest` is served at, which can
 * be below the light client's own head, and the status gives only the latter's slot. Two verified facts bound the
 * head's time:
 *
 * - it is not after the light client's own head;
 * - each block is at least a slot after its parent, so it is at least as many slots after an
 *   earlier dated head as there are blocks between them. Only a missed slot makes it later.
 *
 * Where the two meet, that is the time. Usually they do not, the served block being a slot or two behind: then the
 * earlier bound stands for it, which is the time unless a slot was missed since the last dated head, and a slot
 * early for each that was. Past [MAX_DOUBT_SECONDS] apart, or with no head dated yet, the head has no time. Its
 * number is never changed.
 *
 * Heads are dated by every account the wallet proves anyway: the answer carries its block's proven time. Only when
 * the bounds are more than [USUAL_LAG_SLOTS] apart, so at a start and after missed slots, is an account proven for
 * the time alone: the zero address, which says nothing about the user, in [scope], never in the poll, which must not
 * block, and not again within [retryAfter].
 *
 * The last [KEPT] heads' times are remembered ([headTime]), bounds not. A head that goes down drops its own and
 * all above it: the chain reorganised. Safe from several threads: a change replaces the
 * state whole, a lost one only costs another proof, and one proof runs at a time.
 */
internal class DatedHeads(
    private val inner: EngineChain,
    private val scope: CoroutineScope,
    private val retryAfter: Duration = 3.seconds,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : EngineChain by inner {

    /** The heads dated, ascending. */
    @Volatile
    private var times: Map<Long, Long> = emptyMap()

    /** The head last reported. */
    @Volatile
    private var lastHead = 0L

    // Written only while holding [reading].
    private var asked: TimeMark? = null
    private val reading = Mutex()

    override fun headTime(number: Long): Long? = times[number]

    override fun proveBalance(address: Address): ProvenBalance? = inner.proveBalance(address)?.also { proven ->
        if (proven.time != null && proven.blockNumber > 0) remember(proven.blockNumber, proven.time)
    }

    override fun minedNonce(address: Address): MinedCount? = inner.minedNonce(address)?.also { mined ->
        if (mined.time != null && mined.block > 0) remember(mined.block, mined.time)
    }

    override fun snapshot(): EngineSnapshot {
        val snapshot = inner.snapshot()
        if (snapshot !is EngineSnapshot.Running || snapshot.headBlock <= 0) return snapshot
        val head = snapshot.headBlock
        if (head < lastHead) times = times.filterKeys { it < head }
        lastHead = head
        snapshot.headTimestamp?.let {
            remember(head, it)
            return snapshot
        }
        times[head]?.let { return snapshot.copy(headTimestamp = it) }
        val own = snapshot.ownHead ?: return snapshot
        val last = times.entries.lastOrNull { it.key < head }
        val notBefore = last?.let { it.value + (head - it.key) * own.secondsPerSlot }
        val doubt = notBefore?.let { own.time - it }?.takeIf { it in 0..MAX_DOUBT_SECONDS }
        if (doubt == 0L) remember(head, own.time)
        val usual = doubt != null && doubt <= USUAL_LAG_SLOTS * own.secondsPerSlot
        if (!usual && snapshot.phase == EngineSnapshot.Phase.SYNCED && !snapshot.paused) read()
        return if (doubt != null) snapshot.copy(headTimestamp = notBefore) else snapshot
    }

    /** Reads the time of the block `latest` is served at, in [scope], unless a read runs or one just did. */
    private fun read() {
        if (!reading.tryLock()) return
        if (asked?.let { it.elapsedNow() < retryAfter } == true) {
            reading.unlock()
            return
        }
        scope.launch {
            try {
                minedNonce(NOBODY)
            } catch (e: Throwable) {
                // An engine that fails, a broken native library's Error included, is no answer.
            } finally {
                asked = timeSource.markNow()
                reading.unlock()
            }
        }
    }

    private fun remember(block: Long, time: Long) {
        val before = times
        if (before[block] == time) return
        times = (before + (block to time)).entries.sortedBy { it.key }.takeLast(KEPT).associate { it.key to it.value }
    }

    private companion object {
        /** More heads than `latest` can lag behind the newest one. */
        const val KEPT = 16

        /** As much as `latest` may lag behind the light client's head, and a missed slot or so. */
        const val MAX_DOUBT_SECONDS = 60L

        /** How many slots a block read from Swarm is usually behind the light client's head, at most. */
        const val USUAL_LAG_SLOTS = 2

        val NOBODY: Address = Address.of("0x0000000000000000000000000000000000000000")
    }
}
