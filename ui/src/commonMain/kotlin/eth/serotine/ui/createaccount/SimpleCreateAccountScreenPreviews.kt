package eth.serotine.ui.createaccount

import androidx.compose.runtime.Composable
import eth.serotine.domain.repository.KeyProtection
import eth.serotine.domain.repository.KeyStoreDescription
import eth.serotine.ui.ScreenPreview
import eth.serotine.ui.components.PasswordStep
import eth.serotine.ui.components.briefProtectionText
import eth.serotine.ui.components.protectionText
import org.jetbrains.compose.ui.tooling.preview.Preview

// Create account in simple mode's look (docs/simple-ui.md, *The look*): the same screen and states as
// CreateAccountScreenPreviews, those its look draws differently.

private fun step(protection: KeyProtection): PasswordStep {
    val device = KeyStoreDescription.Ready(passwordSet = false, protection)
    return PasswordStep.New(device.protectionText, device.briefProtectionText)
}

@Preview
@Composable
private fun SimpleCreateAccountShowingPreview() = 
    CreateAccountPreview(CreateAccountUiState.Showing(createAccountPhrase), simple = true)

@Preview
@Composable
private fun SimpleCreateAccountShowingDarkPreview() = 
    CreateAccountPreview(CreateAccountUiState.Showing(createAccountPhrase), darkTheme = true, simple = true)

@Preview
@Composable
private fun SimpleCreateAccountCheckingPreview() = CreateAccountPreview(createAccountAsked, simple = true)

@Preview
@Composable
private fun SimpleCreateAccountNewPasswordPreview() = 
    CreateAccountPreview(createAccountSecuring.copy(step = step(KeyProtection.HARDWARE)), simple = true)

@Preview
@Composable
private fun SimpleCreateAccountPasswordOnlyPreview() = 
    CreateAccountPreview(createAccountSecuring.copy(step = step(KeyProtection.PASSWORD_ONLY)), simple = true)

/** Every preview above, which SimpleCreateAccountScreenPreviewsTest renders: a new preview goes in here too. */
internal val simpleCreateAccountScreenPreviews: List<ScreenPreview> = listOf(
    ScreenPreview("showing") { SimpleCreateAccountShowingPreview() },
    ScreenPreview("showing-dark") { SimpleCreateAccountShowingDarkPreview() },
    ScreenPreview("checking") { SimpleCreateAccountCheckingPreview() },
    ScreenPreview("new-password") { SimpleCreateAccountNewPasswordPreview() },
    ScreenPreview("password-only") { SimpleCreateAccountPasswordOnlyPreview() },
)
