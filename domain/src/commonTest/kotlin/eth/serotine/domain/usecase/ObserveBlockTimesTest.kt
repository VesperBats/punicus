package eth.serotine.domain.usecase

import eth.serotine.domain.model.BlockRef
import eth.serotine.domain.model.Network
import eth.serotine.domain.repository.BlockTimes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveBlockTimesTest {

    private val hash = "0x" + "bb".repeat(32)

    /** Answers what [times] holds, by block and hash; each question noted in [asked]. */
    private class FakeBlockTimes : BlockTimes {
        val times = mutableMapOf<BlockRef, Long>()
        val asked = mutableListOf<Long>()

        override suspend fun timeOf(network: Network, block: Long, blockHash: String?): Long? {
            asked += block
            return times[BlockRef(block, blockHash)]
        }
    }

    @Test
    fun eachWantedBlockIsAskedNewestFirstAndItsTimeKept() = runTest {
        val port = FakeBlockTimes()
        port.times[BlockRef(10, hash)] = 1_000
        port.times[BlockRef(20, hash)] = 2_000
        val wanted = MutableStateFlow(setOf(BlockRef(10, hash), BlockRef(20, hash), BlockRef(30, hash)))

        val times = ObserveBlockTimes(port, retryEvery = 30.seconds)(Network.GNOSIS, wanted)
            .stateIn(backgroundScope + UnconfinedTestDispatcher(testScheduler), SharingStarted.Eagerly, null)
        runCurrent()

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
        val times = ObserveBlockTimes(port)(Network.GNOSIS, MutableStateFlow(setOf(BlockRef(10, hash))))
            .stateIn(backgroundScope + UnconfinedTestDispatcher(testScheduler), SharingStarted.Eagerly, null)
        runCurrent()

        assertEquals(emptyMap(), times.value)
    }
}
