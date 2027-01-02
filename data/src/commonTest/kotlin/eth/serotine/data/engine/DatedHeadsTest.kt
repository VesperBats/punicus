package eth.serotine.data.engine

import eth.serotine.data.engine.EngineSnapshot.Running.OwnHead
import eth.serotine.domain.model.Address
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class DatedHeadsTest {

    private val engine = FakeEngineChain()
    private val clock = TestTimeSource()

    private fun TestScope.dated() = DatedHeads(engine, this, timeSource = clock)

    /**
     * The engine serves [head] from Swarm while the light client's own head is of [notAfter]; a proof at
     * `latest` is of [provenAt], produced at [time].
     */
    private fun served(head: Long, notAfter: Long?, time: Long?, provenAt: Long = head) {
        engine.base.snapshot = running(head = head, headTimestamp = null, ownHead = notAfter?.let { OwnHead(it, 12) })
        engine.transacting.mined = 0
        engine.transacting.minedAt = provenAt
        engine.transacting.minedTime = time
    }

    private fun DatedHeads.head() = (snapshot() as EngineSnapshot.Running).let { it.headBlock to it.headTimestamp }

    /** A chain with head 100 dated 1000 by a proof. */
    private fun TestScope.datedAt100(): DatedHeads {
        val chain = dated()
        served(100, 1_012, 1_000)
        assertEquals(100L to null, chain.head(), "returns at once: the proof runs apart")
        runCurrent()
        assertEquals(100L to 1_000L, chain.head())
        return chain
    }

    @Test
    fun theFirstHeadIsDatedByOneProof() = runTest {
        val chain = datedAt100()
        runCurrent()
        assertEquals(100L to 1_000L, chain.head())
        assertEquals(1, engine.transacting.asked)
        assertEquals(1_000, chain.headTime(100))
    }

    @Test
    fun theLightClientsOwnHeadIsDatedWithoutAProofWhenNoSlotWasMissed() = runTest {
        val chain = datedAt100()
        served(102, 1_024, null)
        assertEquals(102L to 1_024L, chain.head())
        runCurrent()
        assertEquals(1, engine.transacting.asked)
        assertEquals(1_024, chain.headTime(102))
    }

    @Test
    fun aHeadALittleBehindTheLightClientsOwnNeedsNoProof() = runTest {
        val chain = datedAt100()
        clock += 12.seconds
        served(101, 1_036, null)
        assertEquals(101L to 1_012L, chain.head())
        runCurrent()
        assertEquals(1, engine.transacting.asked)
        assertNull(chain.headTime(101), "a bound is not remembered")
    }

    @Test
    fun afterMissedSlotsTheHeadHasTheEarliestTimeItCanHaveUntilItsProof() = runTest {
        val chain = datedAt100()
        clock += 12.seconds
        served(101, 1_048, 1_036)
        assertEquals(101L to 1_012L, chain.head())
        runCurrent()
        assertEquals(101L to 1_036L, chain.head())
    }

    @Test
    fun aBalanceProvenAnywayDatesItsBlock() = runTest {
        val chain = datedAt100()
        served(101, 1_036, null)
        val account = Address.of("0x" + "11".repeat(20))
        engine.base.proofs[account] = ProvenBalance("1", 101, time = 1_024)
        chain.proveBalance(account)
        assertEquals(101L to 1_024L, chain.head())
    }

    @Test
    fun boundsFarApartDateNothing() = runTest {
        val chain = datedAt100()
        served(101, 1_012 + 61, null)
        assertEquals(101L to null, chain.head())
        served(102, 1_012, null)
        assertEquals(102L to null, chain.head(), "contradicting bounds")
        served(103, null, null)
        assertEquals(103L to null, chain.head())
    }

    @Test
    fun aHeadTheEngineDatesIsLeftAsItIsAndRemembered() = runTest {
        val chain = dated()
        engine.base.snapshot = running(head = 200, headTimestamp = 2_400)
        assertEquals(200L to 2_400L, chain.head())
        runCurrent()
        assertEquals(0, engine.transacting.asked)
        assertEquals(2_400, chain.headTime(200))
        assertNull(chain.headTime(199))
    }

    @Test
    fun aReorganisedHeadDropsItsOwnTimeAndTheOnesAboveIt() = runTest {
        val chain = datedAt100()
        for ((block, time) in listOf(101L to 1_012L, 102L to 1_024L)) {
            served(block, time, null)
            chain.head()
        }
        clock += 12.seconds
        served(101, 1_060, 1_036)
        assertEquals(101L to 1_012L, chain.head())
        runCurrent()
        assertEquals(101L to 1_036L, chain.head())
        assertEquals(listOf<Long?>(1_000, 1_036, null), listOf(100L, 101L, 102L).map(chain::headTime))
    }

    @Test
    fun aProofOfAnOlderBlockDropsNoNewerTime() = runTest {
        val chain = datedAt100()
        clock += 12.seconds
        served(101, 1_060, 960, provenAt = 97)
        chain.head()
        runCurrent()
        assertEquals(listOf<Long?>(960, 1_000), listOf(97L, 100L).map(chain::headTime))
        assertEquals(101L to 1_012L, chain.head())
    }

    @Test
    fun aProofThatDoesNotDateTheHeadIsNotMadeAgainAtEveryPollNorWhileAsleep() = runTest {
        val chain = dated()
        served(100, 1_012, null)
        repeat(3) {
            chain.head()
            runCurrent()
        }
        assertEquals(1, engine.transacting.asked)
        clock += 4.seconds
        chain.head()
        runCurrent()
        assertEquals(2, engine.transacting.asked)

        engine.base.snapshot = running(head = 101, headTimestamp = null, paused = true, ownHead = OwnHead(1_024, 12))
        clock += 4.seconds
        chain.head()
        runCurrent()
        assertEquals(2, engine.transacting.asked)
    }
}
