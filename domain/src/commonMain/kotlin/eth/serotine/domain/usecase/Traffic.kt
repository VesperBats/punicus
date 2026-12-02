package eth.serotine.domain.usecase

import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.DayTraffic
import eth.serotine.domain.model.InterfaceMode
import eth.serotine.domain.model.LocalDay
import eth.serotine.domain.model.Network
import eth.serotine.domain.model.TrafficPeriod
import eth.serotine.domain.model.TrafficSource
import eth.serotine.domain.repository.ConnectionCost
import eth.serotine.domain.repository.ConnectionMeter
import eth.serotine.domain.repository.InterfaceModeSetting
import eth.serotine.domain.repository.LocalCalendar
import eth.serotine.domain.repository.NetworkSettings
import eth.serotine.domain.repository.TrafficCounterReads
import eth.serotine.domain.repository.TrafficLedger
import eth.serotine.domain.repository.TrafficMetering
import eth.serotine.domain.repository.TrafficScreenSetting
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * The one recorder of the bytes on the wire, for the life of the process (docs/network-traffic.md):
 * each [sample] reads every counter, adds what grew since the last one to the [ledger]'s today and
 * to this run's totals, and works out the rate over the last [rateWindow]. The app-wide
 * [FollowTraffic] and the Traffic tab's [ObserveTraffic] share one, so no byte is counted twice
 * whichever of them samples. A counter that went down was started anew and counts from zero
 * ([ByteCount.since]); a light client stopped and started again between two samples loses what it
 * moved after the first of them; a source left out of a reading is taken as stopped, so a counter's adapter gives its
 * last answer when a read of a source that runs on fails. Byte counts only: nothing here is chain data.
 */
class RecordTraffic(
    private val counters: List<TrafficCounterReads>,
    private val ledger: TrafficLedger,
    private val calendar: LocalCalendar,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val rateWindow: Duration = RATE_WINDOW,
) {
    private val lock = Mutex()

    /** Each source's counter at the last sample: the lock's. */
    private var last: Map<TrafficSource, ByteCount> = emptyMap()

    /** This run's totals at each recent sample, oldest first, for the rate: the lock's. */
    private val recent = ArrayDeque<Pair<ComparableTimeMark, Map<TrafficSource, ByteCount>>>()

    private val sinceStart = MutableStateFlow<Map<TrafficSource, ByteCount>>(emptyMap())

    private val cost = MutableStateFlow<ConnectionCost?>(null)

    /** The connection's cost as last reported ([connectionChanged]); null until it is. */
    val connectionCost: StateFlow<ConnectionCost?> = cost.asStateFlow()

    /** Reads the counters now and records what grew; see the class. Never throws but for cancellation. */
    suspend fun sample(): TrafficSample = lock.withLock { sampleLocked() }

    /**
     * The connection's cost changed to [now]: what moved before is recorded under the cost it moved
     * at, and what moves from now on under [now].
     */
    suspend fun connectionChanged(now: ConnectionCost) {
        lock.withLock {
            if (cost.value != null) sampleLocked()
            cost.value = now
        }
    }

    private suspend fun sampleLocked(): TrafficSample {
        val read = buildMap { counters.forEach { putAll(it.read()) } }
        val grown = read.mapValues { (source, count) -> count.since(last[source]) }.filterValues { it.total > 0 }
        // Committed whole, or not at all: a sampler cancelled halfway (the tab left) would leave what grew out of
        // the ledger or this run's totals, never to be read again.
        withContext(NonCancellable) {
            if (grown.isNotEmpty()) {
                ledger.add(calendar.today(), grown, metered = cost.value == ConnectionCost.METERED)
                sinceStart.value = sinceStart.value.plus(grown)
            }
            last = read
        }
        val totals = sinceStart.value
        val now = timeSource.markNow()
        recent.addLast(now to totals)
        // The oldest kept is the newest at least rateWindow old, so the rate covers the whole window.
        while (recent.size > 2 && now - recent[1].first >= rateWindow) recent.removeFirst()
        val (then, before) = recent.first()
        val elapsed = now - then
        val perSecond = if (elapsed.isPositive()) {
            totals.mapValues { (source, count) -> count.since(before[source]).per(elapsed) }
        } else {
            null
        }
        return TrafficSample(totals, perSecond, read.keys)
    }

    companion object {
        /** The span the current rate is averaged over. */
        val RATE_WINDOW = 3.seconds
    }
}

/**
 * One [RecordTraffic.sample]: each source's bytes in this run ([sinceStart]), its bytes per second
 * over the last few seconds ([perSecond], null at the first sample, which has nothing to compare
 * with), and the sources counting now ([counting]: a light client that is not running is not).
 */
data class TrafficSample(
    val sinceStart: Map<TrafficSource, ByteCount>,
    val perSecond: Map<TrafficSource, ByteCount>?,
    val counting: Set<TrafficSource>,
)

/**
 * Samples the bytes on the wire every [interval] for as long as it runs, whether or not the Traffic
 * tab is shown, so that today's, this week's and this month's figures have no gaps: the work no
 * screen owns, which a host runs for the life of its process. It follows the connection's cost from
 * [meter], recording each byte under the cost it moved at, and tells the engine ([metering]). When
 * cancelled it records what moved since its last sample and writes the ledger out ([SaveTraffic]). Runs until
 * cancelled.
 */
class FollowTraffic(
    private val record: RecordTraffic,
    private val meter: ConnectionMeter,
    private val metering: TrafficMetering,
    private val save: SaveTraffic,
    private val interval: Duration = SAMPLE_INTERVAL,
) {
    suspend operator fun invoke() {
        try {
            coroutineScope {
                launch {
                    meter.observe().distinctUntilChanged().collect { cost ->
                        metering.setConnectionCost(cost)
                        record.connectionChanged(cost)
                    }
                }
                while (true) {
                    record.sample()
                    delay(interval)
                }
            }
        } finally {
            withContext(NonCancellable) { save() }
        }
    }

    companion object {
        /** How often the bytes are recorded while the Traffic tab is not shown. */
        val SAMPLE_INTERVAL = 30.seconds
    }
}

/**
 * Records what moved since the last sample and writes the [ledger] out: what a host does as the app goes to the
 * background or exits, so that what moved since the last sample is kept too (docs/network-traffic.md).
 */
class SaveTraffic(private val record: RecordTraffic, private val ledger: TrafficLedger) {
    suspend operator fun invoke() {
        record.sample()
        ledger.flush()
    }
}

/**
 * The Traffic tab's figures, sampled every [interval] while collected (docs/network-traffic.md): each
 * source's rate, and its bytes since the app started, today, this week (from Monday) and this month
 * (from the 1st), local time; today's bytes on a metered connection; which networks are on in this
 * wallet and which light clients are counting.
 */
class ObserveTraffic(
    private val record: RecordTraffic,
    private val ledger: TrafficLedger,
    private val calendar: LocalCalendar,
    private val networks: NetworkSettings,
    private val interval: Duration = 1.seconds,
) {
    operator fun invoke(): Flow<TrafficReport> =
        combine(samples(), ledger.observe(), networks.observe(), record.connectionCost) { sample, days, on, cost ->
            val today = calendar.today()
            val todays = days[today].orEmpty()
            TrafficReport(
                perSecond = sample.perSecond,
                totals = mapOf(
                    TrafficPeriod.SINCE_START to sample.sinceStart,
                    TrafficPeriod.TODAY to todays.mapValues { it.value.bytes },
                    TrafficPeriod.THIS_WEEK to days.between(today.weekStart, today),
                    TrafficPeriod.THIS_MONTH to days.between(today.monthStart, today),
                ),
                meteredToday = todays.values
                    .fold(ByteCount.ZERO) { sum, day -> sum + day.metered }
                    .takeIf { cost != null && cost != ConnectionCost.NOT_REPORTED },
                networksOn = on,
                running = sample.counting.mapNotNullTo(mutableSetOf()) { (it as? TrafficSource.Engine)?.network },
            )
        }

    private fun samples(): Flow<TrafficSample> = flow {
        while (true) {
            emit(record.sample())
            delay(interval)
        }
    }

    private fun Map<LocalDay, Map<TrafficSource, DayTraffic>>.between(from: LocalDay, to: LocalDay) =
        filterKeys { it in from..to }.values.fold(emptyMap<TrafficSource, ByteCount>()) { sum, day ->
            sum.plus(day.mapValues { it.value.bytes })
        }
}

/**
 * What the Traffic tab shows: each source's bytes per second ([perSecond], null until there are two
 * samples to compare), its bytes in each [TrafficPeriod] ([totals]; a source with none is left out),
 * today's bytes on a metered connection of all sources together ([meteredToday], null where the
 * platform does not report metering, or before it did), the networks on in this wallet
 * ([networksOn]) and those whose light client is counting now ([running]).
 */
data class TrafficReport(
    val perSecond: Map<TrafficSource, ByteCount>?,
    val totals: Map<TrafficPeriod, Map<TrafficSource, ByteCount>>,
    val meteredToday: ByteCount?,
    val networksOn: Set<Network>,
    val running: Set<Network>,
)

/** Whether the Traffic tab is on, as Settings shows it. */
class ObserveTrafficScreen(private val setting: TrafficScreenSetting) {
    operator fun invoke(): Flow<Boolean> = setting.observe()
}

/** Turns the Traffic tab on or off; false when that could not be saved. */
class SetTrafficScreen(private val setting: TrafficScreenSetting) {
    suspend operator fun invoke(enabled: Boolean): Boolean = setting.set(enabled)
}

/**
 * Whether the bottom bar shows the Traffic tab: its switch is on and the screens are in Detailed
 * view, as the Debug tab ([ObserveDebugTab]). Simple mode hides it and keeps the switch.
 */
class ObserveTrafficTab(
    private val setting: TrafficScreenSetting,
    private val mode: InterfaceModeSetting,
) {
    operator fun invoke(): Flow<Boolean> =
        combine(setting.observe(), mode.observe()) { on, view -> on && view == InterfaceMode.DETAILED }
            .distinctUntilChanged()
}

/** [this] with [more] added, source by source. */
private fun Map<TrafficSource, ByteCount>.plus(more: Map<TrafficSource, ByteCount>): Map<TrafficSource, ByteCount> =
    toMutableMap().apply { more.forEach { (source, count) -> this[source] = (this[source] ?: ByteCount.ZERO) + count } }

/** These bytes, moved over [elapsed], as bytes per second, rounded down. */
private fun ByteCount.per(elapsed: Duration): ByteCount {
    val millis = elapsed.inWholeMilliseconds.coerceAtLeast(1)
    return ByteCount(received * 1_000 / millis, sent * 1_000 / millis)
}
