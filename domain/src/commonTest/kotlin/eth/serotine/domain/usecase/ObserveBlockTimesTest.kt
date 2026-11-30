package eth.serotine.domain.usecase

import eth.serotine.domain.model.BlockRef
import eth.serotine.domain.model.Network
import eth.serotine.domain.repository.BlockTimes
import eth.serotine.domain.repository.ConnectionCost
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveBlockTimesTest {

    private val hash = "0x" + "bb".repeat(32)

    /**
     * Answers what [times] holds, by block and hash, a header read only when it may be ([kept] answers either way);
     * each question noted in [asked]. A block in [blocking] waits for its deferred first.
     */
    private class FakeBlockTimes : BlockTimes {
        val times = mutableMapOf<BlockRef, Long>()
        val kept = mutableMapOf<BlockRef, Long>()
        val asked = mutableListOf<Long>()
        val blocking = mutableMapOf<Long, CompletableDeferred<Unit>>()

        override suspend fun timeOf(network: Network, block: Long, blockHash: String?, mayRead: Boolean): Long? {
            asked += block
            kept[BlockRef(block, blockHash)]?.let { return it }
            if (!mayRead) return null
            blocking[block]?.await()
            return times[BlockRef(block, blockHash)]
        }
    }

    private fun TestScope.observe(
        port: BlockTimes,
        wanted: Flow<Set<BlockRef>>,
        heavy: ObserveHeavyDownloads? = null,
        batch: Duration = Duration.ZERO,
    ): StateFlow<Map<BlockRef, Long>?> =
        ObserveBlockTimes(port, heavy, retryEvery = 30.seconds, batch = batch)(Network.GNOSIS, wanted)
            .stateIn(backgroundScope + UnconfinedTestDispatcher(testScheduler), SharingStarted.Eagerly, null)
            .also { runCurrent() }

    @Test
    fun eachWantedBlockIsAskedNewestFirstAndItsTimeKept() = runTest {
        val port = FakeBlockTimes()
        port.times[BlockRef(10, hash)] = 1_000
        port.times[BlockRef(20, hash)] = 2_000
        val wanted = MutableStateFlow(setOf(BlockRef(10, hash), BlockRef(20, hash), BlockRef(30, hash)))

        val times = observe(port, wanted)

        assertEquals(mapOf(BlockRef(10, hash) to 1_000L, BlockRef(20, hash) to 2_000L), times.value)
        assertEquals(listOf(30L, 20L, 10L), port.asked)

        // A block learned stays; a new one is asked at once; one with no time waits for the retry.
        wanted.value = setOf(BlockRef(30, hash), BlockRef(40, hash))
        runCurrent()
        assertEquals(listOf(30L, 20L, 10L, 40L, 30L), port.asked)
        port.times[BlockRef(30, hash)] = 3_000
        advanceTimeBy(31.seconds)
        runCurrent()
        assertEquals(3_000L, times.value?.get(BlockRef(30, hash)))
        assertEquals(1_000L, times.value?.get(BlockRef(10, hash)), "kept, though no longer wanted")
    }

    @Test
    fun aTimeOfAnotherHashIsNotThisBlocks() = runTest {
        val port = FakeBlockTimes()
        port.times[BlockRef(10, "0x" + "cd".repeat(32))] = 1_000

        val times = observe(port, MutableStateFlow(setOf(BlockRef(10, hash))))

        assertEquals(emptyMap(), times.value)
    }

    @Test
    fun aBlockWantedWhileAPassRunsIsAskedBeforeTheRestOfThatPass() = runTest {
        val port = FakeBlockTimes()
        val slow = CompletableDeferred<Unit>()
        port.blocking[30] = slow
        val wanted = MutableStateFlow(setOf(BlockRef(10, hash), BlockRef(20, hash), BlockRef(30, hash)))
        observe(port, wanted)
        assertEquals(listOf(30L), port.asked, "waiting for block 30's header")

        // The rows at the top of the list (a newer page) come in meanwhile.
        wanted.value = wanted.value + BlockRef(50, hash)
        slow.complete(Unit)
        runCurrent()

        assertEquals(listOf(30L, 50L, 30L, 20L, 10L), port.asked, "the newest first, not after 20 and 10")
    }

    @Test
    fun timesLearnedAreDrawnWithinABatchThoughTheNextReadTakesLong() = runTest {
        val port = FakeBlockTimes()
        port.kept[BlockRef(30, hash)] = 3_000
        port.kept[BlockRef(20, hash)] = 2_000
        port.blocking[10] = CompletableDeferred()
        val wanted = MutableStateFlow(setOf(BlockRef(10, hash), BlockRef(20, hash), BlockRef(30, hash)))

        val times = observe(port, wanted, batch = 300.milliseconds)
        assertEquals(emptyMap(), times.value, "none, at once")
        assertEquals(listOf(30L, 20L, 10L), port.asked, "block 10's read still runs")
        advanceTimeBy(301.milliseconds)
        runCurrent()

        assertEquals(
            mapOf(BlockRef(30, hash) to 3_000L, BlockRef(20, hash) to 2_000L),
            times.value,
            "what was learned meanwhile, after the batch, while block 10's read still runs",
        )
    }

    @Test
    fun offAMeteredConnectionOnlyKeptTimesAreGivenUntilHeavyDownloadsMayRun() = runTest {
        val port = FakeBlockTimes()
        port.kept[BlockRef(20, hash)] = 2_000
        port.times[BlockRef(10, hash)] = 1_000
        val meter = FakeConnectionMeter(ConnectionCost.METERED)
        val heavy = ObserveHeavyDownloads(meter, MemoryMeteredDownloads())

        val times = observe(port, MutableStateFlow(setOf(BlockRef(10, hash), BlockRef(20, hash))), heavy)
        assertEquals(mapOf(BlockRef(20, hash) to 2_000L), times.value, "kept from before, no header read")
        advanceTimeBy(5.seconds * 60)
        runCurrent()
        assertEquals(listOf(20L, 10L), port.asked, "not asked again while nothing may be read")

        meter.cost.value = ConnectionCost.UNMETERED
        runCurrent()
        assertEquals(1_000L, times.value?.get(BlockRef(10, hash)))
    }
}
