package eth.serotine.ui.mnemonicimport

import eth.serotine.ui.Screens
import eth.serotine.ui.renderEach
import kotlin.test.Test

/** Renders every preview in SimpleMnemonicImportScreenPreviews.kt. */
class SimpleMnemonicImportScreenPreviewsTest {

    @Test
    fun everyPreviewRenders() = renderEach(Screens.simpleMnemonicImport)
}
