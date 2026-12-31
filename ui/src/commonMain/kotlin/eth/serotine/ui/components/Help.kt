package eth.serotine.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import eth.serotine.ui.theme.LocalBrief

/** Test tag prefix of a "?" button, followed by what it explains, for UI tests. */
const val HELP_TAG = "help-"

/** Test tag of the explanation a "?" button opened, for UI tests. */
const val HELP_TEXT_TAG = "help-text"

/**
 * A small "?" that opens [text], the explanation of [about] ("Network fee"), in a dialog (docs/simple-ui.md,
 * *Short texts*). The mark is small, its touch target is a full button's. A screen reader hears what it
 * explains. For explanations only: a warning the user must see before acting stays in sight.
 */
@Composable
internal fun HelpButton(about: String, text: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable(about) { mutableStateOf(false) }
    val color = LocalContentColor.current.copy(alpha = 0.7f)
    IconButton(
        onClick = { open = true },
        modifier = modifier.testTag(HELP_TAG + about).semantics { contentDescription = "Explain: $about" },
    ) {
        Box(Modifier.size(20.dp).border(1.5.dp, color, CircleShape), contentAlignment = Alignment.Center) {
            Text(
                "?",
                Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.labelMedium,
                color = color,
            )
        }
    }
    if (open) {
        HelpDialog(about, text, onDismiss = { open = false })
    }
}

/** What a [HelpButton] opens: [text], which explains [about]. */
@Composable
internal fun HelpDialog(about: String, text: String, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(about) },
    text = { Text(text, Modifier.verticalScroll(rememberScrollState()).testTag(HELP_TEXT_TAG)) },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } },
)

/**
 * A form's heading whose explanation is [help]: in simple mode's look behind a "?" beside it. Elsewhere the
 * heading alone, its caller drawing the explanation where it stands ([InlineNote]).
 */
@Composable
internal fun HelpHeading(text: String, help: String?) {
    if (help == null || !LocalBrief.current) {
        Heading(text)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading(text)
            HelpButton(text, help)
        }
    }
}

/** A [Note] that simple mode's look leaves out, because a [HelpHeading] or [HelpButton] explains it there. */
@Composable
internal fun InlineNote(text: String) {
    if (!LocalBrief.current) Note(text)
}

/**
 * [full] where it stands, or, in simple mode's look, [short] with [full] behind a "?" that explains [about].
 * [short] must be true and enough on its own: what the user must know before acting is never only in [full].
 */
@Composable
internal fun Explained(
    full: String,
    short: String,
    about: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodySmall,
    color: Color = Color.Unspecified,
) {
    if (!LocalBrief.current || short == full) {
        Text(full, modifier, style = style, color = color)
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(short, Modifier.weight(1f, fill = false), style = style, color = color)
            HelpButton(about, full)
        }
    }
}

/**
 * That this window cannot be kept out of a screen capture here, in the error colour (rule 8 of
 * docs/keys-and-signing.md). Always in sight; simple mode's look keeps it to one line.
 */
@Composable
internal fun CaptureNotBlocked(modifier: Modifier = Modifier) = Explained(
    full = "Screenshots and screen recordings of this window cannot be blocked here. Make sure nothing is " +
        "recording your screen.",
    short = "Make sure nothing is recording your screen.",
    about = "Screen recording",
    modifier = modifier,
    color = MaterialTheme.colorScheme.error,
)
