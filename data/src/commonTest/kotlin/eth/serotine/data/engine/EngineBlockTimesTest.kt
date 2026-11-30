package eth.serotine.data.engine

import eth.serotine.domain.model.Network
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory

@OptIn(ExperimentalCoroutinesApi::class)
class EngineBlockTimesTest {

    private val directory = Path(SystemTemporaryDirectory, "serotine-block-times-${Random.nextLong().toULong()}")
    private val file = Path(directory, "block-times-100.json")
    private val clock = TestTimeSource()
    private val chain = FakeChain().apply { snapshot = running(finalized = 39_000_000) }
    private val hash = "0x" + "ab".repeat(32)
    private val sibling = "0x" + "cd".repeat(32)

    /** Block [number]'s header as the engine's `getBlockByNumber` answers it, trimmed. */
    private fun header(number: Long, hash: String = this.hash, timestamp: Long = 1_763_000_000) =
        """{"number":"0x${number.toString(16)}","hash":"$hash","timestamp":"0x${timestamp.toString(16)}"}"""

    /** Counts each header read, answering what [FakeChain.blocks] holds. */
    private val reads = mutableListOf<Long>()
    private val counting = object : VerifiedChain by chain {
        override fun blockByNumber(number: Long): String? {
            reads += number
            return chain.blockByNumber(number)
        }
    }

    private fun TestScope.times(kept: Boolean = true) = EngineBlockTimes(
        Network.GNOSIS,
        counting,
        StandardTestDispatcher(testScheduler),
        kept = if (kept) BlockTimesFile(file.toString(), StandardTestDispatcher(testScheduler)) else null,
        retryAfter = 1.minutes,
        longestRetry = 4.minutes,
        timeSource = clock,
    )

    @AfterTest
    fun cleanUp() {
        if (SystemFileSystem.exists(directory)) {
            SystemFileSystem.list(directory).forEach { SystemFileSystem.delete(it) }
            SystemFileSystem.delete(directory)
        }
    }

    @Test
    fun aBlocksTimeIsItsVerifiedHeadersReadOnceAndKeptAcrossARestart() = runTest {
        chain.blocks[38_000_000] = header(38_000_000)
        val times = times()

        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_000, hash))
        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_000, hash))
        assertEquals(listOf(38_000_000L), reads, "read once")

        chain.blocks.clear()
        assertEquals(1_763_000_000, times().timeOf(Network.GNOSIS, 38_000_000, hash), "kept in its file")
        assertEquals(1_763_000_000, times().timeOf(Network.GNOSIS, 38_000_000, null), "finalized when read")
        assertEquals(1, reads.size, "never read again")
    }

    @Test
    fun aHeaderOfAnotherBlockOrAnotherHashDatesNothing() = runTest {
        val times = times()
        chain.blocks[38_000_000] = header(38_000_064)
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash), "the head's header, not the block asked")

        chain.blocks[38_000_001] = header(38_000_001, hash = sibling)
        assertNull(times.timeOf(Network.GNOSIS, 38_000_001, hash), "a sibling a reorganisation put in its place")

        chain.blocks[38_000_002] = header(38_000_002)
        assertNull(times.timeOf(Network.ETHEREUM, 38_000_002, hash), "another network's block")
        assertNull(times.timeOf(Network.GNOSIS, 38_000_002, "0xAB"), "a hash that is no hash")
        assertEquals(emptyList(), reads.filter { it == 38_000_002L })
    }

    @Test
    fun aKeptHeaderAnswersOnlyForItsOwnHashAndWithoutOneOnlyOnceFinal() = runTest {
        chain.snapshot = running(finalized = 37_000_000)
        chain.blocks[38_000_000] = header(38_000_000)
        val times = times()
        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_000, hash))

        chain.blocks.clear()
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, sibling), "another block of that number")
        clock += 5.minutes
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, null), "not final when read: only by its hash")
    }

    @Test
    fun aFreshHeaderOfABlockNotFinalDatesItOnlyByItsHash() = runTest {
        chain.snapshot = running(finalized = 37_000_000)
        chain.blocks[38_000_000] = header(38_000_000)
        val times = times()

        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, null), "a reorganisation may still replace it")
        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_000, hash), "kept, and its own")
        assertEquals(1, reads.size)
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, null), "backed off, not read again")
        assertEquals(1, reads.size)
    }

    @Test
    fun aRowOfAReplacedBlockBacksOffOnlyItselfAndTheBlockAtThatNumberIsDatedAtOnce() = runTest {
        chain.blocks[38_000_000] = header(38_000_000, hash = sibling)
        val times = times()

        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash), "the orphan a stale row names")
        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_000, sibling), "the canonical block's")
        assertEquals(1, reads.size, "dated by the header already read")
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash))
        assertEquals(1, reads.size, "the orphan backed off")
    }

    @Test
    fun withoutLeaveToReadOnlyATimeKeptIsGiven() = runTest {
        chain.blocks[38_000_000] = header(38_000_000)
        chain.blocks[38_000_001] = header(38_000_001)
        val times = times()
        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_000, hash))

        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_000, hash, mayRead = false))
        assertNull(times.timeOf(Network.GNOSIS, 38_000_001, hash, mayRead = false))
        assertEquals(listOf(38_000_000L), reads, "no header read for it")
        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_001, hash), "not backed off for that")
    }

    @Test
    fun aFailedReadIsBackedOffLongerEachTime() = runTest {
        val times = times(kept = false)
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash))
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash))
        assertEquals(1, reads.size, "not read again at once")

        clock += 1.minutes
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash))
        assertEquals(2, reads.size, "read again after a minute")
        clock += 1.minutes
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash))
        assertEquals(2, reads.size, "then after two")

        chain.blocks[38_000_000] = header(38_000_000)
        clock += 1.minutes
        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_000, hash))
        assertEquals(3, reads.size)
    }

    @Test
    fun nothingIsReadWhileTheLightClientIsNotSyncedOrPaused() = runTest {
        chain.blocks[38_000_000] = header(38_000_000)
        val times = times()
        chain.snapshot = running(phase = EngineSnapshot.Phase.SYNCING)
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash))
        chain.snapshot = running(paused = true)
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash))
        chain.snapshot = EngineSnapshot.Stopped(off = false)
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash))
        assertEquals(emptyList(), reads)

        chain.snapshot = running(finalized = 39_000_000)
        assertEquals(1_763_000_000, times.timeOf(Network.GNOSIS, 38_000_000, hash), "no back-off for not reading")
    }

    @Test
    fun anEngineThatThrowsIsNoAnswer() = runTest {
        val throwing = object : VerifiedChain by chain {
            override fun blockByNumber(number: Long): String? = throw IllegalStateException("JNA")
        }
        val times = EngineBlockTimes(Network.GNOSIS, throwing, StandardTestDispatcher(testScheduler))
        assertNull(times.timeOf(Network.GNOSIS, 38_000_000, hash))
    }

    @Test
    fun aHeaderIsReadWithItsNumberHashAndTime() {
        assertEquals(BlockHeader(16, hash, 1_763_000_000), blockHeaderOf(header(16)))
        val upper = "0x" + hash.drop(2).uppercase()
        assertEquals(BlockHeader(16, hash, 1), blockHeaderOf(header(16, hash = upper, 1)), "its hash lower-cased")
        assertNull(blockHeaderOf("""{"number":"0x10","timestamp":"0x1"}"""), "no hash")
        assertNull(blockHeaderOf("""{"number":"0x10","hash":"0x12","timestamp":"0x1"}"""), "a hash too short")
        assertNull(blockHeaderOf("null"))
        assertNull(blockHeaderOf("not json"))
        assertNull(blockHeaderOf(null))
    }
}
