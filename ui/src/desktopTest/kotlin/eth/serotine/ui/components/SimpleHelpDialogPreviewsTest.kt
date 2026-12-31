package eth.serotine.ui.components

import eth.serotine.ui.Screens
import eth.serotine.ui.renderEach
import kotlin.test.Test

/** Renders every preview in SimpleHelpDialogPreviews.kt. */
class SimpleHelpDialogPreviewsTest {

    @Test
    fun everyPreviewRenders() = renderEach(Screens.simpleHelpDialog)
}
