package eth.serotine.ui.mnemonicimport

import androidx.compose.runtime.Composable
import eth.serotine.domain.repository.KeyProtection
import eth.serotine.domain.repository.KeyStoreDescription
import eth.serotine.ui.ScreenPreview
import eth.serotine.ui.components.PasswordStep
import eth.serotine.ui.components.briefProtectionText
import eth.serotine.ui.components.protectionText
import org.jetbrains.compose.ui.tooling.preview.Preview

// Import phrase or key in simple mode's look (docs/simple-ui.md, *The look*): the same screen and states as
// MnemonicImportScreenPreviews, those its look draws differently.

private val device = KeyStoreDescription.Ready(passwordSet = false, KeyProtection.HARDWARE)

private val step = PasswordStep.New(device.protectionText, device.briefProtectionText)

@Preview
@Composable
private fun SimpleMnemonicImportPhrasePreview() =
    MnemonicImportPreview(mnemonicImportTyped.copy(step = step), simple = true)

@Preview
@Composable
private fun SimpleMnemonicImportPhraseDarkPreview() = 
    MnemonicImportPreview(mnemonicImportTyped.copy(step = step), darkTheme = true, simple = true)

@Preview
@Composable
private fun SimpleMnemonicImportKeyPreview() =
    MnemonicImportPreview(mnemonicImportKeyTyped.copy(step = step), simple = true)

/** Every preview above, which SimpleMnemonicImportScreenPreviewsTest renders: a new preview goes in here too. */
internal val simpleMnemonicImportScreenPreviews: List<ScreenPreview> = listOf(
    ScreenPreview("phrase") { SimpleMnemonicImportPhrasePreview() },
    ScreenPreview("phrase-dark") { SimpleMnemonicImportPhraseDarkPreview() },
    ScreenPreview("key") { SimpleMnemonicImportKeyPreview() },
)
