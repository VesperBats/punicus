package eth.serotine.ui.settings

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import eth.serotine.ui.APP_VERSION
import eth.serotine.ui.components.HELP_TAG
import eth.serotine.ui.components.HELP_TEXT_TAG
import eth.serotine.ui.components.LightClientHealth.VERIFIED
import eth.serotine.ui.theme.SerotineTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test

/** Renders the stateless [SimpleSettingsScreen] headless. */
class SimpleSettingsScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val detailedViewChanges = mutableListOf<Boolean>()

    private fun show() = rule.setContent {
        SerotineTheme {
            SimpleSettingsScreen(
                SettingsUiState(
                    listOf(
                        NetworkRow(
                            11_155_111,
                            "Sepolia",
                            true,
                            "1 account · Verified at block 9,412,118 · 8 s ago",
                            VERIFIED,
                            testnet = true,
                            simpleLine = "Test network · live",
                        ),
                    ),
                    APP_VERSION,
                ),
                onCurrency = {},
                onTokens = {},
                onSecurity = {},
                onScreenCaptureChange = {},
                onDebugScreenChange = {},
                onDetailedViewChange = { detailedViewChanges += it },
            )
        }
    }

    @Test
    fun aNetworkSaysHowItStandsWithoutABlockNumber() {
        show()

        rule.onNodeWithText("Test network · live").assertIsDisplayed()
        rule.onNodeWithText("Verified at block", substring = true).assertDoesNotExist()
    }

    @Test
    fun detailedViewCanBeTurnedOn() {
        show()
        rule.onNodeWithTag(SETTINGS_DETAILED_VIEW_TAG).assertDoesNotExist()

        rule.onNodeWithTag(SETTINGS_ADVANCED_TAG).performScrollTo().performClick()
        rule.onNodeWithTag(SETTINGS_DETAILED_VIEW_TAG).performScrollTo().performClick()
        assertEquals(listOf(true), detailedViewChanges)
    }

    @Test
    fun aChangeThatWasNotSavedIsInSightWithoutOpeningAdvanced() {
        rule.setContent {
            SerotineTheme {
                SimpleSettingsScreen(
                    SettingsUiState(
                        emptyList(),
                        APP_VERSION,
                        addressIndex = AddressIndexItem(on = true, text = "Could not be saved", notSaved = true),
                    ),
                    onCurrency = {},
                    onTokens = {},
                    onSecurity = {},
                    onScreenCaptureChange = {},
                    onDebugScreenChange = {},
                )
            }
        }

        rule.onNodeWithText("Could not be saved").performScrollTo().assertIsDisplayed()
    }

    /** The whole of it is behind the "?", and the tap on it does not move the switch it stands beside. */
    @Test
    fun theQuestionMarkInASwitchsRowOnlyExplains() {
        val changes = mutableListOf<Boolean>()
        rule.setContent {
            SerotineTheme {
                SimpleSettingsScreen(
                    SettingsUiState(emptyList(), APP_VERSION),
                    onCurrency = {},
                    onTokens = {},
                    onSecurity = {},
                    onScreenCaptureChange = {},
                    onDebugScreenChange = {},
                    onSignWhileSyncingChange = { changes += it },
                    advancedAtStart = true,
                )
            }
        }

        rule.onNodeWithTag(HELP_TAG + "Sign while syncing").performScrollTo().performClick()
        rule.onNodeWithTag(HELP_TEXT_TAG).assertTextEquals(SIGN_WHILE_SYNCING)
        assertEquals(emptyList(), changes)
    }

    /** One name for a switch: on its row, in its "?" and in the dialog that says why it is greyed out (#411). */
    @Test
    fun aSwitchHasOneNameOnItsRowAndInItsDialogs() {
        rule.setContent {
            SerotineTheme {
                SimpleSettingsScreen(
                    SettingsUiState(
                        emptyList(),
                        APP_VERSION,
                        addressIndex = AddressIndexItem(false, "Not here", unavailableReason = "No index here."),
                    ),
                    onCurrency = {},
                    onTokens = {},
                    onSecurity = {},
                    onScreenCaptureChange = {},
                    onDebugScreenChange = {},
                    advancedAtStart = true,
                )
            }
        }

        rule.onNodeWithTag(HELP_TAG + OLDER_ACTIVITY_TITLE).assertExists()
        rule.onNodeWithTag(SETTINGS_ADDRESS_INDEX_TAG).performScrollTo().performClick()
        rule.onNodeWithText("No index here.").assertIsDisplayed()
        rule.onAllNodesWithText(OLDER_ACTIVITY_TITLE).assertCountEquals(2)
    }
}
