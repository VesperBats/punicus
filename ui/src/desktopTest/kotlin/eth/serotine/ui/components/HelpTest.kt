package eth.serotine.ui.components

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import eth.serotine.ui.theme.SerotineTheme
import eth.serotine.ui.theme.SimpleLook
import org.junit.Rule
import org.junit.Test

/** What a "?" hides and opens (docs/simple-ui.md, *Short texts*). */
class HelpTest {

    @get:Rule
    val rule = createComposeRule()

    private fun show(simple: Boolean, short: String = "A few words") = rule.setContent {
        SerotineTheme { SimpleLook(on = simple) { Explained("The whole explanation", short, "Fee") } }
    }

    @Test
    fun inSimpleModeTheExplanationIsBehindAQuestionMark() {
        show(simple = true)

        rule.onNodeWithText("A few words").assertIsDisplayed()
        rule.onNodeWithText("The whole explanation").assertDoesNotExist()

        rule.onNodeWithContentDescription("Explain: Fee").assertHasClickAction().performClick()
        rule.onNodeWithTag(HELP_TEXT_TAG).assertIsDisplayed()
        rule.onNodeWithText("The whole explanation").assertIsDisplayed()

        rule.onNodeWithText("Got it").performClick()
        rule.onNodeWithText("The whole explanation").assertDoesNotExist()
    }

    @Test
    fun inDetailedViewItIsInSightWithNoQuestionMark() {
        show(simple = false)

        rule.onNodeWithText("The whole explanation").assertIsDisplayed()
        rule.onNodeWithText("A few words").assertDoesNotExist()
        rule.onNodeWithTag(HELP_TAG + "Fee").assertDoesNotExist()
    }

    @Test
    fun aTextWithNoMoreToSayHasNoQuestionMark() {
        show(simple = true, short = "The whole explanation")

        rule.onNodeWithText("The whole explanation").assertIsDisplayed()
        rule.onNodeWithTag(HELP_TAG + "Fee").assertDoesNotExist()
    }
}
