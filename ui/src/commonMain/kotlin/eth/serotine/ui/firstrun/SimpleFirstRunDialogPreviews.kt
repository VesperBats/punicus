package eth.serotine.ui.firstrun

import androidx.compose.runtime.Composable
import eth.serotine.ui.ScreenPreview
import org.jetbrains.compose.ui.tooling.preview.Preview

// The first start's notice in simple mode's look (docs/simple-ui.md, *Short texts*): its headings, and its lines
// once asked for.

@Preview
@Composable
private fun SimpleFirstRunNoticePreview() = FirstRunPreview(simple = true)

@Preview
@Composable
private fun SimpleFirstRunNoticeDarkPreview() = FirstRunPreview(darkTheme = true, simple = true)

@Preview
@Composable
private fun SimpleFirstRunNoticeMorePreview() = FirstRunPreview(simple = true, more = true)

/** Every preview above, which SimpleFirstRunDialogPreviewsTest renders: a new preview goes in here too. */
internal val simpleFirstRunDialogPreviews: List<ScreenPreview> = listOf(
    ScreenPreview("notice") { SimpleFirstRunNoticePreview() },
    ScreenPreview("notice-dark") { SimpleFirstRunNoticeDarkPreview() },
    ScreenPreview("notice-more") { SimpleFirstRunNoticeMorePreview() },
)
