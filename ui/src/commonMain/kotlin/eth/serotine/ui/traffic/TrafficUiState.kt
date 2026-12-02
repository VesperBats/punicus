package eth.serotine.ui.traffic

/**
 * Everything the Traffic tab renders (docs/network-traffic.md): its [sections], the first adding up
 * all of them, then one per network and one for the app's own connections; today's bytes on a
 * metered connection ([metered]), and the [notes] on what is and is not counted. No section until
 * the first figures are read ([loading]). Byte counts only, display-ready: no chain data.
 */
data class TrafficUiState(
    val sections: List<TrafficSection> = emptyList(),
    val metered: String? = null,
    val notes: List<String> = TRAFFIC_NOTES,
) {
    /** Whether the first figures are still being read. */
    val loading: Boolean get() = sections.isEmpty()
}

/**
 * One block of the tab: its [title] ("All networks", "Ethereum"), how its source stands ([status],
 * "Running", "Off in Settings → Networks"; null when nothing to say), drawn [dimmed] while it is not
 * counting, and its [tables]: the whole first, then its parts.
 */
data class TrafficSection(
    val title: String,
    val status: String? = null,
    val dimmed: Boolean = false,
    val tables: List<TrafficTable>,
)

/** A table of one source or sum: its [title] (null for a section's whole) and its [rows], the rate first. */
data class TrafficTable(val title: String?, val rows: List<TrafficRow>)

/**
 * One row: the [period] ("Now", "Since start", "Today", "This week", "This month") and the bytes
 * [received], [sent] and both ([total]): "1.2 kB/s" for the rate, "4.5 MB" for an amount, "—" while
 * there is none to show.
 */
data class TrafficRow(val period: String, val received: String, val sent: String, val total: String)

/** What the tab says about what it counts, under the figures. */
internal val TRAFFIC_NOTES = listOf(
    "The light clients' bytes are counted by the engine on the wire: execution layer (devp2p, discv4) and " +
        "consensus layer (libp2p, discv5). Not counted: IP, TCP and UDP headers, the address history's Swarm " +
        "reader, fresh checkpoints and Tor. The figures are a floor.",
    "With several networks running, the consensus layer's discovery (discv5) is shared out evenly among them.",
    "The app's own connections count the bodies of what they send and receive, not headers or encryption.",
    "This week starts on Monday and this month on the 1st, local time. About two months are kept on this " +
        "device, and nothing leaves it.",
)
