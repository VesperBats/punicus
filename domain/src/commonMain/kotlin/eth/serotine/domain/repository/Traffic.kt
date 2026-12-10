package eth.serotine.domain.repository

import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.DayTraffic
import eth.serotine.domain.model.LocalDay
import eth.serotine.domain.model.TrafficSource
import kotlinx.coroutines.flow.Flow

/**
 * The port for byte counters on the wire: the engine's per network and layer, or the app's own
 * connections'. A counter only grows while its source runs, and starts from zero again when the
 * source starts again (a light client stopped and started anew): the reader takes a counter that
 * went down as one started anew. Byte counts are no chain data. :data implements it.
 */
interface TrafficCounterReads {
    /**
     * Each source's bytes so far, of the sources counting now: a light client that is not running
     * is left out. Never throws: a source that cannot be read is left out.
     */
    suspend fun read(): Map<TrafficSource, ByteCount>
}

/**
 * The port for the bytes moved per local day, kept so that this week's and this month's figures
 * survive a restart (docs/network-traffic.md). :data keeps the last two months in a file, written
 * every few minutes and on [flush]; a crash loses at most what was added since. Never throws.
 */
interface TrafficLedger {
    /**
     * Adds [bytes] to [day]; to its metered part too when [metered] (moved while the platform
     * reported a metered connection). Re-emits [observe].
     */
    suspend fun add(day: LocalDay, bytes: Map<TrafficSource, ByteCount>, metered: Boolean)

    /**
     * The days kept, each with its bytes per source, re-emitted on each [add]. Empty while the
     * stored days cannot be read; what is added meanwhile is still shown.
     */
    fun observe(): Flow<Map<LocalDay, Map<TrafficSource, DayTraffic>>>

    /** Writes what was added and not written yet. */
    suspend fun flush()
}

/** The port for the device's calendar: which local day it is now, in the device's time zone. */
fun interface LocalCalendar {
    /** Today, where the device is. Never throws. */
    fun today(): LocalDay
}

/**
 * The port that tells the engine what the device's connection costs now, so that the engine's own
 * per-day figures split metered bytes as the Traffic tab does (Myotis's `setNetworkMetering`).
 * Returns at once; never throws.
 */
fun interface TrafficMetering {
    /** The connection's cost now. */
    fun setConnectionCost(cost: ConnectionCost)
}

/**
 * The port for whether the user turned the Traffic tab on in Settings. :data keeps it in a file, so
 * it survives a restart. Off by default.
 */
interface TrafficScreenSetting {
    /** Whether the tab is on, re-emitted on each change; off while the choice cannot be read. Never throws. */
    fun observe(): Flow<Boolean>

    /** Turns the tab on or off; false when that could not be saved, and nothing changed. Never throws. */
    suspend fun set(enabled: Boolean): Boolean
}
