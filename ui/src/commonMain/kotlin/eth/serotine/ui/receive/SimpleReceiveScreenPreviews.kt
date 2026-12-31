package eth.serotine.ui.receive

import androidx.compose.runtime.Composable
import eth.serotine.ui.ScreenPreview
import org.jetbrains.compose.ui.tooling.preview.Preview

// Receive in simple mode's look (docs/simple-ui.md, *The look*): the same screen as ReceiveScreenPreviews.

@Preview
@Composable
private fun SimpleReceiveAccountPreview() = ReceivePreview(receiveOnGnosis, simple = true)

@Preview
@Composable
private fun SimpleReceiveAccountDarkPreview() = ReceivePreview(receiveOnGnosis, darkTheme = true, simple = true)

@Preview
@Composable
private fun SimpleReceiveTestnetPreview() = ReceivePreview(receiveDaily, simple = true)

/** Every preview above, which SimpleReceiveScreenPreviewsTest renders: a new preview goes in here too. */
internal val simpleReceiveScreenPreviews: List<ScreenPreview> = listOf(
    ScreenPreview("account") { SimpleReceiveAccountPreview() },
    ScreenPreview("account-dark") { SimpleReceiveAccountDarkPreview() },
    ScreenPreview("testnet") { SimpleReceiveTestnetPreview() },
)
