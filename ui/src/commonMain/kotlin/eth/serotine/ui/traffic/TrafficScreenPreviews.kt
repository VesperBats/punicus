package eth.serotine.ui.traffic

import androidx.compose.runtime.Composable
import eth.serotine.ui.ScreenPreview
import eth.serotine.ui.theme.SerotineTheme
import org.jetbrains.compose.ui.tooling.preview.Preview

// The Traffic tab in Android Studio's preview pane, one preview per state it draws differently.
// Built from display-ready, made-up figures, as the screen tests are, never from the ViewModel;
// TrafficScreenPreviewsTest renders each one in trafficScreenPreviews, at the end.

/** A table: its rate ([now]) and its periods, each as received, sent and total. */
private fun table(title: String?, now: List<String>, vararg periods: List<String>) = TrafficTable(
    title,
    listOf(TrafficRow("Now", now[0], now[1], now[2])) +
        listOf("Since start", "Today", "This week", "This month").zip(periods) { label, (received, sent, total) ->
            TrafficRow(label, received, sent, total)
        },
)

private val idle = listOf("0.0 kB/s", "0.0 kB/s", "0.0 kB/s")
private val nothing = listOf("0 B", "0 B", "0 B")

private val all = TrafficSection(
    "All",
    tables = listOf(
        table(
            null,
            listOf("38.2 kB/s", "4.4 kB/s", "42.6 kB/s"),
            listOf("12.4 MB", "1.6 MB", "14.0 MB"),
            listOf("37.2 MB", "4.7 MB", "41.9 MB"),
            listOf("173.6 MB", "21.9 MB", "195.5 MB"),
            listOf("508.5 MB", "64.1 MB", "572.6 MB"),
        ),
    ),
)

private val ethereum = TrafficSection(
    "Ethereum",
    status = "Running",
    tables = listOf(
        table(
            null,
            listOf("15.0 kB/s", "1.7 kB/s", "16.7 kB/s"),
            listOf("5.3 MB", "650.0 kB", "5.9 MB"),
            listOf("15.8 MB", "2.0 MB", "17.8 MB"),
            listOf("73.8 MB", "9.1 MB", "82.9 MB"),
            listOf("216.0 MB", "26.6 MB", "242.6 MB"),
        ),
        table(
            "Execution layer (EL)",
            listOf("3.2 kB/s", "0.4 kB/s", "3.6 kB/s"),
            listOf("1.9 MB", "240.0 kB", "2.1 MB"),
            listOf("5.6 MB", "720.0 kB", "6.3 MB"),
            listOf("25.9 MB", "3.4 MB", "29.3 MB"),
            listOf("75.9 MB", "9.8 MB", "85.7 MB"),
        ),
        table(
            "Consensus layer (CL)",
            listOf("11.8 kB/s", "1.3 kB/s", "13.1 kB/s"),
            listOf("3.4 MB", "410.0 kB", "3.8 MB"),
            listOf("10.3 MB", "1.2 MB", "11.5 MB"),
            listOf("47.9 MB", "5.7 MB", "53.6 MB"),
            listOf("140.2 MB", "16.8 MB", "157.0 MB"),
        ),
    ),
)

/** A network's section that is not counting: [status] says why. */
private fun stopped(title: String, status: String) = TrafficSection(
    title,
    status = status,
    dimmed = true,
    tables = listOf(
        table(null, idle, nothing, listOf("2.8 MB", "360.0 kB", "3.2 MB"), listOf("9.1 MB", "1.2 MB", "10.3 MB"),
            listOf("31.4 MB", "4.1 MB", "35.5 MB")),
        table("Execution layer (EL)", idle, nothing, listOf("1.1 MB", "150.0 kB", "1.3 MB"),
            listOf("3.6 MB", "470.0 kB", "4.1 MB"), listOf("12.5 MB", "1.6 MB", "14.1 MB")),
        table("Consensus layer (CL)", idle, nothing, listOf("1.7 MB", "210.0 kB", "1.9 MB"),
            listOf("5.5 MB", "730.0 kB", "6.2 MB"), listOf("18.9 MB", "2.5 MB", "21.4 MB")),
    ),
)

private val app = TrafficSection(
    "The app's own connections",
    tables = listOf(
        table(
            "WalletConnect relay",
            idle,
            listOf("18.4 kB", "6.2 kB", "24.6 kB"),
            listOf("55.2 kB", "18.6 kB", "73.8 kB"),
            listOf("257.6 kB", "86.8 kB", "344.4 kB"),
            listOf("754.4 kB", "254.2 kB", "1.0 MB"),
        ),
        table("CoW order API", idle, nothing, listOf("4.1 kB", "1.3 kB", "5.4 kB"), listOf("4.1 kB", "1.3 kB", "5.4 kB"),
            listOf("12.3 kB", "3.9 kB", "16.2 kB")),
    ),
)

private val running = TrafficUiState(
    sections = listOf(
        all,
        ethereum,
        ethereum.copy(title = "Gnosis Chain"),
        ethereum.copy(title = "Sepolia (testnet)"),
        app,
    ),
    metered = "Today on a metered connection: 2.7 MB of 41.9 MB",
)

/** Gnosis Chain idle, Sepolia turned off; a desktop that reports no metering. */
private val someStopped = running.copy(
    sections = listOf(
        all,
        ethereum,
        stopped("Gnosis Chain", "Not running now: it runs while an account or a screen needs it"),
        stopped("Sepolia (testnet)", "Off: turned off in Settings → Networks"),
        app,
    ),
    metered = "This device does not report whether its connection is metered.",
)

/** Just started: one sample, nothing to work a rate out from yet. */
private val justStarted = running.copy(
    sections = running.sections.map { section ->
        section.copy(
            tables = section.tables.map { table ->
                table.copy(rows = listOf(TrafficRow("Now", "—", "—", "—")) + table.rows.drop(1))
            },
        )
    },
)

@Composable
private fun TrafficPreview(state: TrafficUiState, darkTheme: Boolean = false) {
    SerotineTheme(darkTheme = darkTheme) {
        TrafficScreen(state = state)
    }
}

@Preview
@Composable
private fun TrafficRunningPreview() = TrafficPreview(running)

@Preview
@Composable
private fun TrafficRunningDarkPreview() = TrafficPreview(running, darkTheme = true)

@Preview
@Composable
private fun TrafficSomeStoppedPreview() = TrafficPreview(someStopped)

@Preview
@Composable
private fun TrafficJustStartedPreview() = TrafficPreview(justStarted)

@Preview
@Composable
private fun TrafficLoadingPreview() = TrafficPreview(TrafficUiState())

/** Every preview above, which TrafficScreenPreviewsTest renders: a new preview goes in here too. */
internal val trafficScreenPreviews: List<ScreenPreview> = listOf(
    ScreenPreview("running") { TrafficRunningPreview() },
    ScreenPreview("running-dark") { TrafficRunningDarkPreview() },
    ScreenPreview("some-stopped") { TrafficSomeStoppedPreview() },
    ScreenPreview("just-started") { TrafficJustStartedPreview() },
    ScreenPreview("loading") { TrafficLoadingPreview() },
)
