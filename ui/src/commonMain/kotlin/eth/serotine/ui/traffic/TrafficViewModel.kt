package eth.serotine.ui.traffic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eth.serotine.domain.model.AppService
import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.Network
import eth.serotine.domain.model.TrafficLayer
import eth.serotine.domain.model.TrafficPeriod
import eth.serotine.domain.model.TrafficSource
import eth.serotine.domain.usecase.ObserveTraffic
import eth.serotine.domain.usecase.ObserveTrafficTab
import eth.serotine.domain.usecase.TrafficReport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * The Traffic tab's ViewModel: the figures [ObserveTraffic] samples every second, made into lines on
 * [background]. Sampling stops five seconds after the tab is left ([SharingStarted.WhileSubscribed]);
 * the app-wide recording goes on without it.
 */
class TrafficViewModel(
    observeTraffic: ObserveTraffic,
    background: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    val uiState: StateFlow<TrafficUiState> = observeTraffic()
        .map(::trafficStateOf)
        .flowOn(background)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrafficUiState())
}

/**
 * Whether the bottom bar shows the Traffic tab: its switch on, in Detailed view. One for the app,
 * which `App` creates in the host's scope, as the tabs are the app's and no one screen's.
 */
class TrafficTabViewModel(observeTrafficTab: ObserveTrafficTab) : ViewModel() {
    /** Whether the tab shows; null until the setting has been read, so nothing acts on a guess. */
    val shown: StateFlow<Boolean?> = observeTrafficTab().stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

/** [report] as the tab draws it. */
internal fun trafficStateOf(report: TrafficReport): TrafficUiState {
    val every = buildSet {
        report.perSecond?.keys?.let(::addAll)
        report.totals.values.forEach { addAll(it.keys) }
        Network.entries.forEach { network -> TrafficLayer.entries.forEach { add(TrafficSource.Engine(network, it)) } }
        AppService.entries.forEach { add(TrafficSource.App(it)) }
    }
    val networks = Network.entries.map { network ->
        val layers = TrafficLayer.entries.map { TrafficSource.Engine(network, it) }
        val running = network in report.running
        TrafficSection(
            title = if (network.testnet) "${network.displayName} (testnet)" else network.displayName,
            status = when {
                running -> "Running"
                network in report.networksOn -> "Not running now: it runs while an account or a screen needs it"
                else -> "Off: turned off in Settings → Networks"
            },
            dimmed = !running,
            tables = listOf(
                report.table(null, layers.toSet()),
                report.table("Execution layer (EL)", setOf(layers[TrafficLayer.EL.ordinal])),
                report.table("Consensus layer (CL)", setOf(layers[TrafficLayer.CL.ordinal])),
            ),
        )
    }
    val app = TrafficSection(
        title = "The app's own connections",
        tables = listOf(
            report.table("WalletConnect relay", setOf(TrafficSource.App(AppService.WALLETCONNECT))),
            report.table("CoW order API", setOf(TrafficSource.App(AppService.COW))),
        ),
    )
    val all = TrafficSection(title = "All", tables = listOf(report.table(null, every)))
    val today = report.totals[TrafficPeriod.TODAY].orEmpty().values.fold(ByteCount.ZERO, ByteCount::plus)
    return TrafficUiState(
        sections = listOf(all) + networks + app,
        metered = report.meteredToday?.let { "Today on a metered connection: ${bytes(it.total)} of ${bytes(today.total)}" }
            ?: "This device does not report whether its connection is metered.",
    )
}

/** The table of [sources] added up, titled [title]: the rate, then each period. */
private fun TrafficReport.table(title: String?, sources: Set<TrafficSource>): TrafficTable {
    val rate = perSecond?.let { rates -> sources.sumOf(rates) }
    val rows = listOf(
        TrafficRow(
            "Now",
            rate?.let { perSecond(it.received) } ?: NONE,
            rate?.let { perSecond(it.sent) } ?: NONE,
            rate?.let { perSecond(it.total) } ?: NONE,
        ),
    ) + PERIODS.map { (period, label) ->
        val sum = sources.sumOf(totals[period].orEmpty())
        TrafficRow(label, bytes(sum.received), bytes(sum.sent), bytes(sum.total))
    }
    return TrafficTable(title, rows)
}

private fun Set<TrafficSource>.sumOf(counts: Map<TrafficSource, ByteCount>): ByteCount =
    fold(ByteCount.ZERO) { sum, source -> sum + (counts[source] ?: ByteCount.ZERO) }

private val PERIODS = listOf(
    TrafficPeriod.SINCE_START to "Since start",
    TrafficPeriod.TODAY to "Today",
    TrafficPeriod.THIS_WEEK to "This week",
    TrafficPeriod.THIS_MONTH to "This month",
)

/** What a row shows while there is no rate yet. */
private const val NONE = "—"

/** [count] bytes in SI units, kB = 1,000 B: "512 B", "12.3 kB", "4.5 MB", "1.2 GB". */
internal fun bytes(count: Long): String {
    if (count < 1_000) return "$count B"
    UNITS.forEach { (unit, name) ->
        val shown = tenthsOf(count, unit)
        // 999,960 B is 1.0 MB, not 1000.0 kB.
        if (shown < 10_000 || name == "GB") return "${decimal(shown)} $name"
    }
    error("unreachable")
}

/** [bytesPerSecond] in kB/s, one decimal: "0.0 kB/s", "12.3 kB/s". */
internal fun perSecond(bytesPerSecond: Long): String = "${decimal(tenthsOf(bytesPerSecond, 1_000))} kB/s"

private val UNITS = listOf(1_000L to "kB", 1_000_000L to "MB", 1_000_000_000L to "GB")

/** [value] in tenths of [unit]s, rounded. */
private fun tenthsOf(value: Long, unit: Long): Long = (value * 10 + unit / 2) / unit

/** [tenths] as a number with one decimal. */
private fun decimal(tenths: Long): String = "${tenths / 10}.${tenths % 10}"
