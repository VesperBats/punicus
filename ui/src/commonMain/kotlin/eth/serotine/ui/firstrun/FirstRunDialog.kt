package eth.serotine.ui.firstrun

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import eth.serotine.ui.theme.LocalBrief

/** The tag of the first start's notice, for tests. */
const val FIRST_RUN_DIALOG_TAG = "first-run-dialog"

/** The tag of the button that shows the notice's lines in simple mode, for tests. */
const val FIRST_RUN_MORE_TAG = "first-run-more"

/**
 * The notice of the app's first start (owner's request, 2026-11-26): [text]'s points, and OK, which dismisses it
 * ([onOk]). Tapping outside or Back dismisses it too: the user has seen it. In simple mode's look the headings
 * alone, the lines under them once *Tell me more* is tapped (or at once, [moreAtStart], for a preview).
 */
@Composable
fun FirstRunDialog(text: FirstRunNoticeText, onOk: () -> Unit, moreAtStart: Boolean = false) {
    val brief = LocalBrief.current
    var more by rememberSaveable { mutableStateOf(moreAtStart) }
    AlertDialog(
        onDismissRequest = onOk,
        modifier = Modifier.testTag(FIRST_RUN_DIALOG_TAG),
        title = { Text(text.title) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                text.points.forEach { (heading, line) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(heading, style = MaterialTheme.typography.titleSmall)
                        if (!brief || more) Text(line, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (brief && !more) {
                    TextButton(onClick = { more = true }, Modifier.testTag(FIRST_RUN_MORE_TAG)) { Text("Tell me more") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onOk) { Text("OK") } },
    )
}
