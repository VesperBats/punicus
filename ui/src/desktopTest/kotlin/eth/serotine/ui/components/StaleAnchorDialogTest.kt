package eth.serotine.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import eth.serotine.domain.model.Network
import eth.serotine.domain.repository.LightClientStatus
import eth.serotine.ui.theme.SerotineTheme
import eth.serotine.ui.theme.SimpleLook
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

/** The stale checkpoint's dialog in both views (docs/simple-ui.md, *Short texts*). */
class StaleAnchorDialogTest {

    @get:Rule
    val rule = createComposeRule()

    private val warning = StaleAnchorWarning.of(Network.GNOSIS, LightClientStatus.StaleAnchor(6, 3))

    private fun show(simple: Boolean) = rule.setContent {
        SerotineTheme { SimpleLook(on = simple) { StaleAnchorDialog(warning, onConfirm = {}, onDismiss = {}) } }
    }

    @Test
    fun simpleModeSaysItShortUntilAskedForMore() {
        show(simple = true)

        rule.onNodeWithText(warning.briefBody).assertIsDisplayed()
        rule.onNodeWithText(warning.body).assertDoesNotExist()

        rule.onNodeWithTag(STALE_ANCHOR_MORE_TAG).performScrollTo().performClick()
        rule.onNodeWithText(warning.body).assertExists()
        rule.onNodeWithTag(STALE_ANCHOR_MORE_TAG).assertDoesNotExist()
    }

    @Test
    fun detailedViewSaysAllOfItAtOnce() {
        show(simple = false)

        rule.onNodeWithText(warning.body).assertExists()
        rule.onNodeWithTag(STALE_ANCHOR_MORE_TAG).assertDoesNotExist()
    }

    /** CLAUDE.md, *Trust*: whom each way trusts, and what a made-up chain could and could not do. */
    @Test
    fun theShortFormKeepsWhatEachWayTrustsAndWhatAForgedChainCouldDo() {
        listOf(
            "trusts Gnosis Chain's public checkpoint servers",
            "They see your IP address",
            "trusts the validators who signed about",
            "could be false",
            "nothing moves without your signature",
        ).forEach { assertTrue(it in warning.briefBody, "\"$it\" is missing from: ${warning.briefBody}") }
    }
}
