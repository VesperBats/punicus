package eth.serotine.domain.usecase

import eth.serotine.domain.model.AppService
import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.DayTraffic
import eth.serotine.domain.model.InterfaceMode
import eth.serotine.domain.model.LocalDay
import eth.serotine.domain.model.Network
import eth.serotine.domain.model.TrafficLayer
import eth.serotine.domain.model.TrafficPeriod
import eth.serotine.domain.model.TrafficSource
import eth.serotine.domain.repository.ConnectionCost
import eth.serotine.domain.repository.InterfaceModeSetting
import eth.serotine.domain.repository.LocalCalendar
import eth.serotine.domain.repository.NetworkSettings
import eth.serotine.domain.repository.TrafficCounterReads
import eth.serotine.domain.repository.TrafficLedger
import eth.serotine.domain.repository.TrafficScreenSetting
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** Recording the bytes on the wire and adding them up per period, over fake ports. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrafficTest {

    private val el = TrafficSource.Engine(Network.ETHEREUM, TrafficLayer.EL)
    private val cl = TrafficSource.Engine(Network.ETHEREUM, TrafficLayer.CL)
    private val gnosisEl = TrafficSource.Engine(Network.GNOSIS, TrafficLayer.EL)
    private val cow = TrafficSource.App(AppService.COW)

    private val engine = FakeCounters()
    private val app = FakeCounters()
    private val ledger = MemoryLedger()
    private val calendar = FakeCalendar(LocalDay.parse("2026-12-10")!!) // a Thursday; the 1st was a Tuesday
    private val time = TestTimeSource()
    private val record = RecordTraffic(listOf(engine, app), ledger, calendar, time)

    @Test
    fun eachSampleAddsWhatGrewToTodayAndToThisRun() = runTest {
        engine.counts = mapOf(el to ByteCount(100, 10), cl to ByteCount(50, 5))
        app.counts = mapOf(cow to ByteCount(7, 3))
        record.sample()
        engine.counts = mapOf(el to ByteCount(160, 12), cl to ByteCount(50, 5))
        val sample = record.sample()

        assertEquals(ByteCount(160, 12), sample.sinceStart[el])
        assertEquals(ByteCount(50, 5), sample.sinceStart[cl])
        assertEquals(ByteCount(7, 3), sample.sinceStart[cow])
        assertEquals(DayTraffic(ByteCount(160, 12)), ledger.days.value[calendar.day]?.get(el))
        assertEquals(setOf(el, cl, cow), sample.counting)
    }

    @Test
    fun aCounterStartedAnewCountsFromZeroAndAStoppedOneIsNotCounting() = runTest {
        engine.counts = mapOf(el to ByteCount(1_000, 100))
        record.sample()
        // Ethereum's light client stopped: nothing counting.
        engine.counts = emptyMap()
        assertTrue(record.sample().counting.isEmpty())
        // Started again, its counters from zero.
        engine.counts = mapOf(el to ByteCount(30, 3))
        val sample = record.sample()
        assertEquals(ByteCount(1_030, 103), sample.sinceStart[el])
    }

    @Test
    fun theRateIsAveragedOverTheLastFewSeconds() = runTest {
        engine.counts = mapOf(el to ByteCount(0, 0))
        assertNull(record.sample().perSecond, "nothing to compare the first sample with")
        repeat(4) { second ->
            time += 1.seconds
            engine.counts = mapOf(el to ByteCount(2_000L * (second + 1), 500L * (second + 1)))
            record.sample()
        }
        // 2,000 B and 500 B a second throughout.
        val rate = record.sample().perSecond!!
        assertEquals(ByteCount(2_000, 500), rate[el])

        // A burst in the last second shows, averaged over the window.
        time += 1.seconds
        engine.counts = mapOf(el to ByteCount(8_000 + 6_000, 2_000 + 1_500))
        assertEquals(ByteCount(10_000 / 3, 2_500 / 3), record.sample().perSecond!![el])
    }

    @Test
    fun bytesAreMeteredAsTheConnectionWasWhenTheyMoved() = runTest {
        record.connectionChanged(ConnectionCost.UNMETERED)
        engine.counts = mapOf(el to ByteCount(100, 0))
        // The change records what moved before it at the cost it moved at.
        record.connectionChanged(ConnectionCost.METERED)
        engine.counts = mapOf(el to ByteCount(150, 20))
        record.sample()

        val day = ledger.days.value.getValue(calendar.day).getValue(el)
        assertEquals(ByteCount(150, 20), day.bytes)
        assertEquals(ByteCount(50, 20), day.metered)
    }

    @Test
    fun theReportAddsTheDaysUpPerPeriod() = runTest {
        val today = calendar.day
        ledger.days.value = mapOf(
            today to mapOf(el to DayTraffic(ByteCount(10, 1), metered = ByteCount(4, 1))),
            // Monday this week, the 1st of the month (a Tuesday, last week) and last month.
            today.weekStart to mapOf(el to DayTraffic(ByteCount(100, 10)), gnosisEl to DayTraffic(ByteCount(5, 5))),
            today.monthStart to mapOf(el to DayTraffic(ByteCount(1_000, 100))),
            today.monthStart + -1 to mapOf(el to DayTraffic(ByteCount(10_000, 1_000))),
        )
        record.connectionChanged(ConnectionCost.UNMETERED)
        engine.counts = mapOf(el to ByteCount(3, 0))
        val networks = FakeNetworks(setOf(Network.ETHEREUM, Network.GNOSIS))

        val report = ObserveTraffic(record, ledger, calendar, networks)().first()

        // The sample added 3 bytes to today first.
        assertEquals(ByteCount(3, 0), report.totals.getValue(TrafficPeriod.SINCE_START)[el])
        assertEquals(ByteCount(13, 1), report.totals.getValue(TrafficPeriod.TODAY)[el])
        assertEquals(ByteCount(113, 11), report.totals.getValue(TrafficPeriod.THIS_WEEK)[el])
        assertEquals(ByteCount(5, 5), report.totals.getValue(TrafficPeriod.THIS_WEEK)[gnosisEl])
        assertEquals(ByteCount(1_113, 111), report.totals.getValue(TrafficPeriod.THIS_MONTH)[el])
        assertEquals(ByteCount(4, 1), report.meteredToday)
        assertEquals(setOf(Network.ETHEREUM, Network.GNOSIS), report.networksOn)
        assertEquals(setOf(Network.ETHEREUM), report.running)
    }

    @Test
    fun aPlatformThatReportsNoMeteringShowsNoMeteredFigure() = runTest {
        record.connectionChanged(ConnectionCost.NOT_REPORTED)
        val report = ObserveTraffic(record, ledger, calendar, FakeNetworks(emptySet()))().first()
        assertNull(report.meteredToday)
    }

    @Test
    fun followingSamplesUntilCancelledThenWritesTheLedgerOut() = runTest {
        val meter = FakeConnectionMeter(ConnectionCost.METERED)
        val reported = mutableListOf<ConnectionCost>()
        val job = backgroundScope.launch {
            FollowTraffic(record, meter, { reported += it }, SaveTraffic(record, ledger), interval = 30.seconds)()
        }
        engine.counts = mapOf(el to ByteCount(10, 0))
        runCurrent()
        engine.counts = mapOf(el to ByteCount(25, 0))
        advanceTimeBy(31.seconds)
        assertEquals(listOf(ConnectionCost.METERED), reported)
        assertEquals(ByteCount(25, 0), ledger.days.value.getValue(calendar.day).getValue(el).bytes)

        assertFalse(ledger.flushed)
        // What moved since the last sample is recorded before the ledger is written out.
        engine.counts = mapOf(el to ByteCount(40, 2))
        job.cancel()
        runCurrent()
        assertTrue(ledger.flushed)
        assertEquals(ByteCount(40, 2), ledger.days.value.getValue(calendar.day).getValue(el).bytes)
    }

    @Test
    fun aSampleCancelledWhileTheLedgerWritesIsStillCommittedWhole() = runTest {
        val slow = object : TrafficLedger by ledger {
            override suspend fun add(day: LocalDay, bytes: Map<TrafficSource, ByteCount>, metered: Boolean) {
                kotlinx.coroutines.delay(1_000)
                ledger.add(day, bytes, metered)
            }
        }
        val recorder = RecordTraffic(listOf(engine), slow, calendar, time)
        engine.counts = mapOf(el to ByteCount(100, 10))
        val sampling = backgroundScope.launch { recorder.sample() }
        runCurrent()
        sampling.cancel()
        advanceTimeBy(2_000)
        assertEquals(ByteCount(100, 10), ledger.days.value.getValue(calendar.day).getValue(el).bytes)
        // The next sample adds only what grew since.
        engine.counts = mapOf(el to ByteCount(130, 10))
        assertEquals(ByteCount(130, 10), recorder.sample().sinceStart[el])
    }

    @Test
    fun theTabShowsOnlyWithItsSwitchOnInDetailedView() = runTest {
        val setting = MemoryTrafficSetting()
        val mode = MemoryMode(InterfaceMode.DETAILED)
        assertFalse(ObserveTrafficTab(setting, mode)().first(), "off by default")
        assertTrue(SetTrafficScreen(setting)(true))
        assertTrue(ObserveTrafficScreen(setting)().first())
        assertTrue(ObserveTrafficTab(setting, mode)().first())
        mode.mode.value = InterfaceMode.SIMPLE
        assertFalse(ObserveTrafficTab(setting, mode)().first())
    }

    private class FakeCounters : TrafficCounterReads {
        var counts: Map<TrafficSource, ByteCount> = emptyMap()
        override suspend fun read(): Map<TrafficSource, ByteCount> = counts
    }

    private class FakeCalendar(val day: LocalDay) : LocalCalendar {
        override fun today(): LocalDay = day
    }

    private class MemoryLedger : TrafficLedger {
        val days = MutableStateFlow<Map<LocalDay, Map<TrafficSource, DayTraffic>>>(emptyMap())
        var flushed = false

        override suspend fun add(day: LocalDay, bytes: Map<TrafficSource, ByteCount>, metered: Boolean) {
            val sources = days.value[day].orEmpty().toMutableMap()
            bytes.forEach { (source, count) ->
                sources[source] = (sources[source] ?: DayTraffic(ByteCount.ZERO)) +
                    DayTraffic(count, if (metered) count else ByteCount.ZERO)
            }
            days.value = days.value + (day to sources)
        }

        override fun observe(): Flow<Map<LocalDay, Map<TrafficSource, DayTraffic>>> = days

        override suspend fun flush() {
            flushed = true
        }
    }

    private class FakeNetworks(on: Set<Network>) : NetworkSettings {
        private val state = MutableStateFlow(on)
        override fun observe(): Flow<Set<Network>> = state
        override suspend fun setEnabled(network: Network, on: Boolean): Boolean = true
    }

    private class MemoryTrafficSetting : TrafficScreenSetting {
        private val enabled = MutableStateFlow(false)
        override fun observe(): Flow<Boolean> = enabled
        override suspend fun set(enabled: Boolean): Boolean {
            this.enabled.value = enabled
            return true
        }
    }

    private class MemoryMode(initial: InterfaceMode) : InterfaceModeSetting {
        val mode = MutableStateFlow(initial)
        override fun observe(): Flow<InterfaceMode> = mode
        override suspend fun set(mode: InterfaceMode): Boolean {
            this.mode.value = mode
            return true
        }
    }
}
