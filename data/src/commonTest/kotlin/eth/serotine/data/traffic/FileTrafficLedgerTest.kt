package eth.serotine.data.traffic

import eth.serotine.domain.model.AppService
import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.DayTraffic
import eth.serotine.domain.model.LocalDay
import eth.serotine.domain.model.Network
import eth.serotine.domain.model.TrafficLayer
import eth.serotine.domain.model.TrafficSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

/** The bytes per day, in memory and in their file, against [eth.serotine.domain.repository.TrafficLedger]'s contract. */
@OptIn(ExperimentalCoroutinesApi::class)
class FileTrafficLedgerTest {

    private val directory = Path(SystemTemporaryDirectory, "serotine-traffic-${Random.nextLong().toULong()}")
    private val file = Path(directory, "traffic.json")
    private val time = TestTimeSource()

    private val el = TrafficSource.Engine(Network.ETHEREUM, TrafficLayer.EL)
    private val gnosisCl = TrafficSource.Engine(Network.GNOSIS, TrafficLayer.CL)
    private val relay = TrafficSource.App(AppService.WALLETCONNECT)
    private val today = LocalDay.parse("2026-12-10")!!

    private fun TestScope.ledger(keepDays: Long = 62) =
        FileTrafficLedger(file.toString(), StandardTestDispatcher(testScheduler), keepDays = keepDays, timeSource = time)

    @AfterTest
    fun cleanUp() {
        if (SystemFileSystem.exists(directory)) {
            SystemFileSystem.list(directory).forEach { SystemFileSystem.delete(it) }
            SystemFileSystem.delete(directory)
        }
    }

    @Test
    fun bytesAddUpPerDayAndSourceWithTheirMeteredPart() = runTest {
        val ledger = ledger()
        ledger.add(today, mapOf(el to ByteCount(100, 10), relay to ByteCount(5, 6)), metered = false)
        ledger.add(today, mapOf(el to ByteCount(50, 5)), metered = true)
        ledger.add(today + 1, mapOf(gnosisCl to ByteCount(1, 2)), metered = false)

        val days = ledger.observe().first()
        assertEquals(DayTraffic(ByteCount(150, 15), ByteCount(50, 5)), days[today]?.get(el))
        assertEquals(DayTraffic(ByteCount(5, 6)), days[today]?.get(relay))
        assertEquals(DayTraffic(ByteCount(1, 2)), days[today + 1]?.get(gnosisCl))
    }

    @Test
    fun theDaysSurviveARestartOnceWritten() = runTest {
        val first = ledger()
        first.add(today, mapOf(el to ByteCount(100, 10)), metered = false)
        // Written at the first add; the next ones wait for the interval or a flush.
        first.add(today, mapOf(el to ByteCount(1, 1)), metered = true)
        assertEquals(DayTraffic(ByteCount(100, 10)), ledger().observe().first()[today]?.get(el))

        first.flush()
        assertEquals(DayTraffic(ByteCount(101, 11), ByteCount(1, 1)), ledger().observe().first()[today]?.get(el))

        time += 6.minutes
        first.add(today, mapOf(relay to ByteCount(3, 3)), metered = false)
        assertEquals(DayTraffic(ByteCount(3, 3)), ledger().observe().first()[today]?.get(relay), "written after 5 min")
    }

    @Test
    fun onlyTheLastDaysAreKept() = runTest {
        val ledger = ledger(keepDays = 3)
        ledger.add(today, mapOf(el to ByteCount(1, 0)), metered = false)
        ledger.add(today + 2, mapOf(el to ByteCount(1, 0)), metered = false)
        ledger.add(today + 3, mapOf(el to ByteCount(1, 0)), metered = false)
        assertEquals(setOf(today + 2, today + 3), ledger.observe().first().keys)
    }

    @Test
    fun aNewerFileIsNeverWrittenOver() = runTest {
        SystemFileSystem.createDirectories(directory)
        val newer = """{"version":99,"days":[]}"""
        SystemFileSystem.sink(file).buffered().use { it.writeString(newer) }

        val ledger = ledger()
        ledger.add(today, mapOf(el to ByteCount(7, 7)), metered = false)
        ledger.flush()

        assertEquals(DayTraffic(ByteCount(7, 7)), ledger.observe().first()[today]?.get(el), "kept in memory")
        assertEquals(newer, SystemFileSystem.source(file).buffered().use { it.readString() })
    }

    @Test
    fun aSourceThisVersionDoesNotKnowIsCopiedAsideAndTheRestRead() = runTest {
        SystemFileSystem.createDirectories(directory)
        SystemFileSystem.sink(file).buffered().use {
            it.writeString(
                """{"version":1,"days":[{"day":"2026-12-10","sources":[""" +
                    """{"source":"1:el","received":4,"sent":2},{"source":"42:el","received":9,"sent":9}]}]}""",
            )
        }
        val days = ledger().observe().first()
        assertEquals(mapOf<TrafficSource, DayTraffic>(el to DayTraffic(ByteCount(4, 2))), days[today])
        assertTrue(SystemFileSystem.list(directory).any { "damaged" in it.name }, "the original kept aside")
        assertFalse(SystemFileSystem.source(file).buffered().use { it.readString() }.contains("42:el"))
    }
}
