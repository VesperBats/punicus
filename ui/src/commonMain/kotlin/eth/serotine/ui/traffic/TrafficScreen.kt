package eth.serotine.ui.traffic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Test tag of a section, followed by its title, for UI tests. */
const val TRAFFIC_SECTION_TAG = "traffic-section-"

/** Test tag of the line on metered bytes, for UI tests. */
const val TRAFFIC_METERED_TAG = "traffic-metered"

/** Binds [TrafficScreen] to its ViewModel. */
@Composable
fun TrafficRoute(viewModel: TrafficViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TrafficScreen(state, modifier)
}

/**
 * The Traffic tab as a pure function of [state] (docs/network-traffic.md): the bytes sent and
 * received now and over each period, for all of them, per network and its layers, and for the app's
 * own connections; a network not counting drawn dimmed, with why. Nothing here is chain data, and
 * nothing on it can be acted on.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrafficScreen(state: TrafficUiState, modifier: Modifier = Modifier) {
    Scaffold(modifier = modifier, topBar = { TopAppBar(title = { Text("Traffic") }) }) { padding ->
        if (state.loading) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.sections.forEach { Section(it) }
            state.metered?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(TRAFFIC_METERED_TAG))
            }
            state.notes.forEach { note ->
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Section(section: TrafficSection) {
    Card(Modifier.fillMaxWidth().testTag(TRAFFIC_SECTION_TAG + section.title)) {
        Column(
            Modifier.padding(12.dp).alpha(if (section.dimmed) DIMMED else 1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(section.title, style = MaterialTheme.typography.titleMedium)
            section.status?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            section.tables.forEachIndexed { index, table ->
                if (index > 0) HorizontalDivider()
                Table(table)
            }
        }
    }
}

@Composable
private fun Table(table: TrafficTable) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        table.title?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
        val header = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
        Line("", "↓ Received", "↑ Sent", "Total", header)
        table.rows.forEachIndexed { index, row ->
            val style = MaterialTheme.typography.bodySmall
            Line(
                row.period,
                row.received,
                row.sent,
                row.total,
                // The rate first, in bold: what moves now.
                if (index == 0) style.copy(fontWeight = FontWeight.SemiBold) else style,
            )
        }
    }
}

@Composable
private fun Line(period: String, received: String, sent: String, total: String, style: TextStyle) {
    Row(Modifier.fillMaxWidth()) {
        Text(period, style = style, modifier = Modifier.weight(1.1f))
        listOf(received, sent, total).forEach {
            Text(it, style = style, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

/** How a section not counting now is drawn. */
private const val DIMMED = 0.6f
