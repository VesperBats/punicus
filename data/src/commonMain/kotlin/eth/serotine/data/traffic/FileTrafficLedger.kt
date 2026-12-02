package eth.serotine.data.traffic

import eth.serotine.data.files.VersionedJsonFile
import eth.serotine.data.files.VersionedJsonFile.Decision
import eth.serotine.domain.model.AppService
import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.DayTraffic
import eth.serotine.domain.model.LocalDay
import eth.serotine.domain.model.Network
import eth.serotine.domain.model.TrafficLayer
import eth.serotine.domain.model.TrafficSource
import eth.serotine.domain.repository.TrafficLedger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * [TrafficLedger] kept in memory and in the file at [path] (a [VersionedJsonFile]): the bytes of each
 * local day, per source, of the last [keepDays] days. Byte counts only: no address, no chain data, no
 * key material. Read once, at the first use; from then on the memory is the truth, written out whole
 * at the first [add], then at most every [writeEvery] while bytes come in, and on [flush]. A crash
 * loses at most what was added since the last write. A file that cannot be read (a newer format, a
 * permission) is never written over: the days start empty in memory and stay unsaved. A damaged one
 * is set aside, as every [VersionedJsonFile] is; an entry it cannot decode (a source a later version
 * added) is copied aside with the file.
 */
class FileTrafficLedger(
    path: String,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val writeEvery: Duration = WRITE_EVERY,
    private val keepDays: Long = KEEP_DAYS,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : TrafficLedger {

    private val file = VersionedJsonFile(
        path,
        dispatcher,
        what = "network traffic",
        formatVersion = FORMAT_VERSION,
        empty = Days(emptyMap()),
        decode = { _, text -> decode(text) },
        encode = ::encode,
        incomplete = { _, days -> days.skipped },
    )

    private val lock = Mutex()

    /** The days, once read: the lock's to change. */
    private val days = MutableStateFlow<Map<LocalDay, Map<TrafficSource, DayTraffic>>?>(null)

    /** Whether something was added since the last write. The lock's. */
    private var unsaved = false

    /** When the file was last written, null before the first write. The lock's. */
    private var written: TimeMark? = null

    /**
     * Whether the memory holds what the file held: false while it could not be read, and the days in
     * memory are this run's alone, to be added to the file's rather than written over them. The lock's.
     */
    private var holdsFile = false

    override suspend fun add(day: LocalDay, bytes: Map<TrafficSource, ByteCount>, metered: Boolean) {
        if (bytes.isEmpty()) return
        lock.withLock {
            val all = loaded().toMutableMap()
            val sources = all[day].orEmpty().toMutableMap()
            bytes.forEach { (source, count) ->
                val moved = DayTraffic(count, if (metered) count else ByteCount.ZERO)
                sources[source] = sources[source]?.plus(moved) ?: moved
            }
            all[day] = sources
            val oldest = day + -(keepDays - 1)
            days.value = all.filterKeys { it >= oldest }
            unsaved = true
            if (written.let { it == null || it.elapsedNow() >= writeEvery }) write()
        }
    }

    override fun observe(): Flow<Map<LocalDay, Map<TrafficSource, DayTraffic>>> = flow {
        lock.withLock { loaded() }
        emitAll(days.filterNotNull())
    }

    override suspend fun flush() {
        lock.withLock { if (unsaved) write() }
    }

    /** The days in memory, read from the file the first time. The lock's. */
    private suspend fun loaded(): Map<LocalDay, Map<TrafficSource, DayTraffic>> {
        days.value?.let { return it }
        val read = file.observe().first()
        holdsFile = read is VersionedJsonFile.Read.Loaded
        val stored = (read as? VersionedJsonFile.Read.Loaded)?.value?.byDay.orEmpty()
        days.value = stored
        return stored
    }

    /**
     * Writes the days in memory whole, or, while the memory does not hold what the file held, added to
     * what it holds now; a file that cannot be read is left as it is. The lock's.
     */
    private suspend fun write() {
        val all = days.value ?: return
        written = timeSource.markNow()
        var next = all
        val saved = file.change(notSaved = false) { stored ->
            if (!holdsFile) next = merged(stored.byDay, all)
            Decision(true, next = Days(next))
        }
        if (saved) {
            unsaved = false
            holdsFile = true
            days.value = next
        }
    }

    /** What the file holds: [byDay], and whether an entry was [skipped] as not decodable. */
    private class Days(
        val byDay: Map<LocalDay, Map<TrafficSource, DayTraffic>>,
        val skipped: Boolean = false,
    )

    /** The file's layout. [version] comes first and is always written. */
    @Serializable
    private class StoredDays(val version: Int, val days: List<StoredDay>)

    @Serializable
    private class StoredDay(val day: String, val sources: List<StoredSource>)

    /** One source's bytes of a day: [received] and [sent], and of them those moved while metered. */
    @Serializable
    private class StoredSource(
        val source: String,
        val received: Long,
        val sent: Long,
        val meteredReceived: Long = 0,
        val meteredSent: Long = 0,
    )

    private companion object {
        const val FORMAT_VERSION = 1

        /** [a] and [b] added up, day by day and source by source. */
        fun merged(
            a: Map<LocalDay, Map<TrafficSource, DayTraffic>>,
            b: Map<LocalDay, Map<TrafficSource, DayTraffic>>,
        ): Map<LocalDay, Map<TrafficSource, DayTraffic>> = (a.keys + b.keys).associateWith { day ->
            val x = a[day].orEmpty()
            val y = b[day].orEmpty()
            (x.keys + y.keys).associateWith { source ->
                listOfNotNull(x[source], y[source]).reduce(DayTraffic::plus)
            }
        }
        val JSON = Json

        fun decode(text: String): Days {
            var skipped = false
            val byDay = JSON.decodeFromString(StoredDays.serializer(), text).days.mapNotNull { stored ->
                val day = LocalDay.parse(stored.day) ?: run {
                    skipped = true
                    return@mapNotNull null
                }
                val sources = stored.sources.mapNotNull { entry ->
                    val source = sourceOf(entry.source)
                    val traffic = try {
                        DayTraffic(ByteCount(entry.received, entry.sent), ByteCount(entry.meteredReceived, entry.meteredSent))
                    } catch (e: IllegalArgumentException) {
                        null // a negative count
                    }
                    if (source == null || traffic == null) {
                        skipped = true
                        null
                    } else {
                        source to traffic
                    }
                }.toMap()
                day to sources
            }.toMap()
            return Days(byDay, skipped)
        }

        fun encode(days: Days): String = JSON.encodeToString(
            StoredDays.serializer(),
            StoredDays(
                FORMAT_VERSION,
                days.byDay.entries.sortedBy { it.key }.map { (day, sources) ->
                    StoredDay(
                        day.toString(),
                        sources.map { (source, traffic) ->
                            StoredSource(
                                idOf(source),
                                traffic.bytes.received,
                                traffic.bytes.sent,
                                traffic.metered.received,
                                traffic.metered.sent,
                            )
                        }.sortedBy { it.source },
                    )
                },
            ),
        )

        /** A source's id in the file: `1:el`, `100:cl`, `app:cow`. */
        fun idOf(source: TrafficSource): String = when (source) {
            is TrafficSource.Engine -> "${source.network.chainId}:${source.layer.name.lowercase()}"
            is TrafficSource.App -> "app:${source.service.name.lowercase()}"
        }

        /** The source [id] names, or null for one this version does not know. */
        fun sourceOf(id: String): TrafficSource? {
            val (head, tail) = id.split(':').takeIf { it.size == 2 } ?: return null
            if (head == "app") return AppService.entries.firstOrNull { it.name.lowercase() == tail }?.let(TrafficSource::App)
            val network = head.toLongOrNull()?.let(Network::ofChainId) ?: return null
            val layer = TrafficLayer.entries.firstOrNull { it.name.lowercase() == tail } ?: return null
            return TrafficSource.Engine(network, layer)
        }

        /** About two months: this month and the last, whatever day it is. */
        const val KEEP_DAYS = 62L

        /** How often bytes coming in are written out at most. */
        val WRITE_EVERY = 5.minutes
    }
}
