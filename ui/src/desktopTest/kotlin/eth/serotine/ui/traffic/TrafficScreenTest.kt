package eth.serotine.ui.traffic

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import eth.serotine.ui.theme.SerotineTheme
import org.junit.Rule
import org.junit.Test

/** Renders the stateless [TrafficScreen] headless. */
class TrafficScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private fun show(state: TrafficUiState) = rule.setContent { SerotineTheme { TrafficScreen(state) } }

    private fun table(title: String?, now: String, today: String) = TrafficTable(
        title,
        listOf(TrafficRow("Now", now, "0.1 kB/s", now), TrafficRow("Today", today, "1.0 kB", today)),
    )

    @Test
    fun eachSectionShowsItsStatusAndItsTables() {
        show(
            TrafficUiState(
                sections = listOf(
                    TrafficSection("All", tables = listOf(table(null, "12.3 kB/s", "4.5 MB"))),
                    TrafficSection(
                        "Gnosis Chain",
                        status = "Off: turned off in Settings → Networks",
                        dimmed = true,
                        tables = listOf(table("Consensus layer (CL)", "0.0 kB/s", "7.7 MB")),
                    ),
                ),
                metered = "Today on a metered connection: 1.0 MB of 4.5 MB",
            ),
        )

        rule.onNodeWithTag(TRAFFIC_SECTION_TAG + "All").assertIsDisplayed()
        // Received and total, in the rate's row.
        rule.onAllNodesWithText("12.3 kB/s").assertCountEquals(2)
        rule.onNodeWithTag(TRAFFIC_SECTION_TAG + "Gnosis Chain").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Off: turned off in Settings → Networks").assertIsDisplayed()
        rule.onNodeWithText("Consensus layer (CL)").assertIsDisplayed()
        rule.onAllNodesWithText("7.7 MB").assertCountEquals(2)
        rule.onNodeWithTag(TRAFFIC_METERED_TAG).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(TRAFFIC_NOTES.first()).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun nothingButAProgressIndicatorBeforeTheFirstFigures() {
        show(TrafficUiState())
        rule.onNodeWithText("Traffic").assertIsDisplayed()
        rule.onNodeWithText(TRAFFIC_NOTES.first()).assertDoesNotExist()
    }
}
