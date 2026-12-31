package eth.serotine.ui.createaccount

import eth.serotine.ui.Screens
import eth.serotine.ui.renderEach
import kotlin.test.Test

/** Renders every preview in SimpleCreateAccountScreenPreviews.kt. */
class SimpleCreateAccountScreenPreviewsTest {

    @Test
    fun everyPreviewRenders() = renderEach(Screens.simpleCreateAccount)
}
