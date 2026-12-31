package eth.serotine.ui.security

import androidx.compose.runtime.Composable
import eth.serotine.domain.model.WalletPassword
import eth.serotine.domain.repository.KeyProtection
import eth.serotine.domain.repository.KeyStoreDescription
import eth.serotine.domain.repository.PasswordCost
import eth.serotine.ui.ScreenPreview
import eth.serotine.ui.components.briefProtectionText
import eth.serotine.ui.components.protectionText
import org.jetbrains.compose.ui.tooling.preview.Preview

// Settings → Security in simple mode's look (docs/simple-ui.md, *The look*): the same screen as
// SecurityScreenPreviews.

private fun kept(protection: KeyProtection, cost: PasswordCost = PasswordCost.STANDARD): SecurityUiState.Ready {
    val device = KeyStoreDescription.Ready(passwordSet = true, protection, passwordCost = cost)
    return securityOff.copy(protection = device.protectionText, briefProtection = device.briefProtectionText)
}

@Preview
@Composable
private fun SimpleSecurityOffPreview() = SecurityPreview(kept(KeyProtection.HARDWARE), simple = true)

@Preview
@Composable
private fun SimpleSecurityOffDarkPreview() = 
    SecurityPreview(kept(KeyProtection.HARDWARE), darkTheme = true, simple = true)

@Preview
@Composable
private fun SimpleSecurityAskingPasswordPreview() = SecurityPreview(
    kept(KeyProtection.HARDWARE).copy(enabling = PasswordPrompt(WalletPassword("made-up preview password"))),
    simple = true,
)

@Preview
@Composable
private fun SimpleSecurityPasswordOnlyPreview() = SecurityPreview(kept(KeyProtection.PASSWORD_ONLY), simple = true)

@Preview
@Composable
private fun SimpleSecurityLessMemoryPreview() = 
    SecurityPreview(kept(KeyProtection.HARDWARE, PasswordCost.LESS_MEMORY), simple = true)

/** Every preview above, which SimpleSecurityScreenPreviewsTest renders: a new preview goes in here too. */
internal val simpleSecurityScreenPreviews: List<ScreenPreview> = listOf(
    ScreenPreview("off") { SimpleSecurityOffPreview() },
    ScreenPreview("off-dark") { SimpleSecurityOffDarkPreview() },
    ScreenPreview("asking-password") { SimpleSecurityAskingPasswordPreview() },
    ScreenPreview("password-only") { SimpleSecurityPasswordOnlyPreview() },
    ScreenPreview("less-memory") { SimpleSecurityLessMemoryPreview() },
)
