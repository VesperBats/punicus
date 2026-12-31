package eth.serotine.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import eth.serotine.ui.theme.SerotineTheme
import eth.serotine.ui.theme.SimpleLook
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test

/** [UnlockFields]: when simple mode's look keeps the password field away, and when it must not. */
class UnlockTest {

    @get:Rule
    val rule = createComposeRule()

    private var unlock by mutableStateOf(UnlockStep(biometrics = true))

    private var biometrics = 0

    private fun show(simple: Boolean = true) = rule.setContent {
        SerotineTheme {
            SimpleLook(on = simple) {
                Column {
                    UnlockFields(
                        unlock,
                        signing = false,
                        canSign = false,
                        canSignWithBiometrics = true,
                        signLabel = "Sign and send on Ethereum",
                        signingLabel = "Signing…",
                        onPasswordChange = {},
                        onSign = {},
                        onSignWithBiometrics = { biometrics++ },
                        passwordTag = "password",
                        signTag = "sign",
                    )
                }
            }
        }
    }

    @Test
    fun aFingerprintIsOfferedFirstAndThePasswordOnRequest() {
        show()

        rule.onNodeWithTag("password").assertDoesNotExist()
        rule.onNodeWithText("With your fingerprint or face").assertIsDisplayed()
        rule.onNodeWithText("Sign and send on Ethereum").performClick()
        assertEquals(1, biometrics)

        rule.onNodeWithTag(UNLOCK_USE_PASSWORD_TAG).performClick()
        rule.onNodeWithTag("password").assertIsDisplayed()
    }

    @Test
    fun whereTheFingerprintFailedThePasswordIsThere() {
        show()

        unlock = unlock.copy(error = "Not recognized")
        rule.onNodeWithTag("password").assertIsDisplayed()
        rule.onNodeWithText("Not recognized").assertIsDisplayed()
    }

    @Test
    fun withoutBiometricsThePasswordIsThere() {
        unlock = UnlockStep(biometrics = false)
        show()

        rule.onNodeWithTag("password").assertIsDisplayed()
    }

    @Test
    fun detailedViewAlwaysShowsThePassword() {
        show(simple = false)

        rule.onNodeWithTag("password").assertIsDisplayed()
    }
}
