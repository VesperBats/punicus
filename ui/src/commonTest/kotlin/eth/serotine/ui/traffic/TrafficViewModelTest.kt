package eth.serotine.ui.traffic

import eth.serotine.domain.model.AppService
import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.InterfaceMode
import eth.serotine.domain.model.LocalDay
import eth.serotine.domain.model.Network
import eth.serotine.domain.model.TrafficLayer
import eth.serotine.domain.model.TrafficSource
import eth.serotine.domain.repository.ConnectionCost
import eth.serotine.domain.usecase.ObserveTraffic
import eth.serotine.domain.usecase.ObserveTrafficTab
import eth.serotine.domain.usecase.RecordTraffic
import eth.serotine.ui.FakeTrafficCounters
import eth.serotine.ui.MemoryInterfaceMode
import eth.serotine.ui.MemoryNetworkSettings
import eth.serotine.ui.MemoryTrafficLedger
import eth.serotine.ui.MemoryTrafficScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class TrafficViewModelTest {

    private val ethEl = TrafficSource.Engine(Network.ETHEREUM, TrafficLayer.EL)
    private val ethCl = TrafficSource.Engine(Network.ETHEREUM, TrafficLayer.CL)
    private val relay = TrafficSource.App(AppService.WALLETCONNECT)

    private val counters = FakeTrafficCounters()
    private val ledger = MemoryTrafficLedger()
    private val today = LocalDay.parse("2026-12-10")!!
    private val time = TestTimeSource()
    private val record = RecordTraffic(listOf(counters), ledger, { today }, time)
    private val networks = MemoryNetworkSettings(setOf(Network.ETHEREUM, Network.GNOSIS))

    private fun TestScope.viewModel() = TrafficViewModel(
        ObserveTraffic(record, ledger, { today }, networks),
        background = UnconfinedTestDispatcher(testScheduler),
    )

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun showsEachNetworkAndLayerNowAndPerPeriod() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        record.connectionChanged(ConnectionCost.METERED)
        counters.counts = mapOf(ethEl to ByteCount(0, 0), ethCl to ByteCount(0, 0))
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        // The first sample: nothing to work a rate out from.
        val first = viewModel.uiState.value
        assertEquals(listOf("—", "—", "—"), first.sections.first().tables.single().rows.first().cells())

        counters.counts = mapOf(
            ethEl to ByteCount(12_300, 1_000),
            ethCl to ByteCount(2_000_000, 450_000),
            relay to ByteCount(800, 200),
        )
        time += 1.seconds
        advanceTimeBy(1_001)
        val state = viewModel.uiState.value

        assertEquals(
            listOf("All", "Ethereum", "Gnosis Chain", "Sepolia (testnet)", "The app's own connections"),
            state.sections.map { it.title },
        )
        val all = state.sections[0].tables.single().rows
        assertEquals(listOf("Now", "2013.1 kB/s", "451.2 kB/s", "2464.3 kB/s"), all[0].row())
        assertEquals(listOf("Since start", "2.0 MB", "451.2 kB", "2.5 MB"), all[1].row())

        val ethereum = state.sections[1]
        assertEquals("Running", ethereum.status)
        assertEquals(false, ethereum.dimmed)
        assertEquals(listOf(null, "Execution layer (EL)", "Consensus layer (CL)"), ethereum.tables.map { it.title })
        assertEquals(listOf("Today", "12.3 kB", "1.0 kB", "13.3 kB"), ethereum.tables[1].rows[2].row())

        val gnosis = state.sections[2]
        assertTrue(gnosis.dimmed)
        assertEquals("Not running now: it runs while an account or a screen needs it", gnosis.status)
        assertEquals("Off: turned off in Settings → Networks", state.sections[3].status)

        val relayRows = state.sections[4].tables.first { it.title == "WalletConnect relay" }.rows
        assertEquals(listOf("This month", "800 B", "200 B", "1.0 kB"), relayRows[4].row())
        assertEquals("Today on a metered connection: 2.5 MB of 2.5 MB", state.metered)
    }

    @Test
    fun aDeviceThatReportsNoMeteringSaysSo() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        record.connectionChanged(ConnectionCost.NOT_REPORTED)
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        assertEquals("This device does not report whether its connection is metered.", viewModel.uiState.value.metered)
    }

    @Test
    fun bytesAreShownInSiUnits() {
        assertEquals("0 B", bytes(0))
        assertEquals("999 B", bytes(999))
        assertEquals("1.0 kB", bytes(1_000))
        assertEquals("1.0 MB", bytes(999_960))
        assertEquals("4.6 MB", bytes(4_560_000))
        assertEquals("1.2 GB", bytes(1_234_000_000))
        assertEquals("1234.0 GB", bytes(1_234_000_000_000))
        assertEquals("0.0 kB/s", perSecond(0))
        assertEquals("0.4 kB/s", perSecond(420))
        assertEquals("12.3 kB/s", perSecond(12_345))
    }

    @Test
    fun theTabShowsWithItsSwitchOnInDetailedViewOnly() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val setting = MemoryTrafficScreen(enabled = true)
        val mode = MemoryInterfaceMode(InterfaceMode.SIMPLE)
        val tab = TrafficTabViewModel(ObserveTrafficTab(setting, mode))
        runCurrent()
        assertEquals(false, tab.shown.value)
        mode.mode.value = InterfaceMode.DETAILED
        runCurrent()
        assertEquals(true, tab.shown.value)
        setting.enabled.value = false
        runCurrent()
        assertEquals(false, tab.shown.value)
    }

    @Test
    fun nothingIsShownBeforeTheFirstFigures() {
        val state = TrafficUiState()
        assertTrue(state.loading)
        assertNull(state.metered)
    }

    private fun TrafficRow.cells() = listOf(received, sent, total)

    private fun TrafficRow.row() = listOf(period, received, sent, total)
}
