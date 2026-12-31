package eth.serotine.ui.components

import androidx.compose.runtime.Composable
import eth.serotine.ui.ScreenPreview
import eth.serotine.ui.theme.SerotineTheme
import eth.serotine.ui.theme.SimpleLook
import org.jetbrains.compose.ui.tooling.preview.Preview

// What a "?" opens (docs/simple-ui.md, *Short texts*).

@Composable
private fun SimpleHelpDialogPreview(darkTheme: Boolean = false) {
    SerotineTheme(darkTheme = darkTheme) {
        SimpleLook { HelpDialog("Fee", FEE_EXPLAINED, onDismiss = {}) }
    }
}

@Preview
@Composable
private fun SimpleHelpPreview() = SimpleHelpDialogPreview()

@Preview
@Composable
private fun SimpleHelpDarkPreview() = SimpleHelpDialogPreview(darkTheme = true)

/** Every preview above, which SimpleHelpDialogPreviewsTest renders: a new preview goes in here too. */
internal val simpleHelpDialogPreviews: List<ScreenPreview> = listOf(
    ScreenPreview("network-fee") { SimpleHelpPreview() },
    ScreenPreview("network-fee-dark") { SimpleHelpDarkPreview() },
)
