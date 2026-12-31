package eth.serotine.ui.receive

import eth.serotine.ui.Screens
import eth.serotine.ui.renderEach
import kotlin.test.Test

/** Renders every preview in SimpleReceiveScreenPreviews.kt. */
class SimpleReceiveScreenPreviewsTest {

    @Test
    fun everyPreviewRenders() = renderEach(Screens.simpleReceive)
}
