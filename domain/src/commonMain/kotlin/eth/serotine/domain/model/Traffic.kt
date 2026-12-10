package eth.serotine.domain.model

/**
 * Where bytes on the wire come from, as the Traffic tab counts them (docs/network-traffic.md): a
 * network's light client, by layer ([Engine]), or one of the app's own services ([App]). Counting
 * bytes says nothing about the chain: no figure here is chain data, and none reaches a signature.
 */
sealed interface TrafficSource {

    /** The embedded engine's light client of [network], its [layer]'s connections. */
    data class Engine(val network: Network, val layer: TrafficLayer) : TrafficSource

    /** One of the app's own connections outside the engine. */
    data class App(val service: AppService) : TrafficSource
}

/** A light client's layer, as the engine counts its bytes. */
enum class TrafficLayer {
    /** The execution layer: devp2p sessions (RLPx) and their discovery (discv4). */
    EL,

    /** The consensus layer: libp2p and its discovery (discv5). */
    CL,
}

/** The app's own connections that are not the engine's. */
enum class AppService {
    /** WalletConnect's relay (docs/walletconnect.md). */
    WALLETCONNECT,

    /** CoW Protocol's order API (docs/swaps.md). */
    COW,
}

/**
 * A count of bytes [received] and [sent], never negative. [total] is both; [plus] adds two counts, and
 * [since] what grew from an earlier reading of the same counter.
 */
data class ByteCount(val received: Long, val sent: Long) {
    init {
        require(received >= 0 && sent >= 0) { "a byte count is never negative" }
    }

    /** Both directions together. */
    val total: Long get() = received + sent

    operator fun plus(other: ByteCount): ByteCount = ByteCount(received + other.received, sent + other.sent)

    /**
     * What this counter moved since it read [earlier]: the difference, or, when either direction went
     * down, all of it, since a counter that went down was started anew (a light client stopped and
     * started again counts from zero).
     */
    fun since(earlier: ByteCount?): ByteCount = when {
        earlier == null -> this
        received < earlier.received || sent < earlier.sent -> this
        else -> ByteCount(received - earlier.received, sent - earlier.sent)
    }

    companion object {
        /** Nothing moved. */
        val ZERO = ByteCount(0, 0)
    }
}

/** The bytes of one local day: all of them ([bytes]), and of those, the ones moved on a metered connection. */
data class DayTraffic(val bytes: ByteCount, val metered: ByteCount = ByteCount.ZERO) {
    operator fun plus(other: DayTraffic): DayTraffic = DayTraffic(bytes + other.bytes, metered + other.metered)
}

/** The spans the Traffic tab adds bytes up over. */
enum class TrafficPeriod {
    /** Since this run of the app started. */
    SINCE_START,

    /** Today, local time. */
    TODAY,

    /** Since Monday, local time, today included. */
    THIS_WEEK,

    /** Since the 1st of the month, local time, today included. */
    THIS_MONTH,
}

/**
 * A local calendar day, as the number of days since 1970-01-01 ([epochDay]). The calendar is the
 * proleptic Gregorian one, ISO 8601's: weeks start on Monday. Pure arithmetic: which day it is
 * where the device is, its time zone, is the [eth.serotine.domain.repository.LocalCalendar]'s.
 */
data class LocalDay(val epochDay: Long) : Comparable<LocalDay> {

    /** The day of the week, 1 for Monday to 7 for Sunday. 1970-01-01 was a Thursday. */
    val dayOfWeek: Int get() = ((epochDay + 3).mod(7L) + 1).toInt()

    /** The Monday that starts this day's week. */
    val weekStart: LocalDay get() = LocalDay(epochDay - (dayOfWeek - 1))

    /** The first of this day's month. */
    val monthStart: LocalDay get() = civil().let { (year, month, _) -> of(year, month, 1) }

    /** This day [days] later (earlier when negative). */
    operator fun plus(days: Long): LocalDay = LocalDay(epochDay + days)

    override fun compareTo(other: LocalDay): Int = epochDay.compareTo(other.epochDay)

    /** ISO 8601's form, `2026-12-01`. */
    override fun toString(): String = civil().let { (year, month, day) ->
        "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
    }

    /** Year, month (1–12) and day of the month (1–31): Howard Hinnant's `civil_from_days`. */
    private fun civil(): Triple<Long, Int, Int> {
        val z = epochDay + 719_468
        val era = z.floorDiv(146_097L)
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val day = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
        val year = yoe + era * 400 + if (month <= 2) 1 else 0
        return Triple(year, month, day)
    }

    companion object {
        /** [year]-[month]-[day]: Howard Hinnant's `days_from_civil`. Throws for a month or day out of range. */
        fun of(year: Long, month: Int, day: Int): LocalDay {
            require(month in 1..12 && day in 1..31) { "not a date: $year-$month-$day" }
            val y = if (month <= 2) year - 1 else year
            val era = y.floorDiv(400L)
            val yoe = y - era * 400
            val mp = if (month > 2) month - 3 else month + 9
            val doy = (153 * mp + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return LocalDay(era * 146_097 + doe - 719_468)
        }

        /** The day `YYYY-MM-DD` names, or null for anything else. */
        fun parse(text: String): LocalDay? {
            val match = ISO.matchEntire(text) ?: return null
            val (year, month, day) = match.destructured
            val m = month.toInt()
            val d = day.toInt()
            if (m !in 1..12 || d !in 1..31) return null
            return of(year.toLong(), m, d).takeIf { it.toString() == text }
        }

        private val ISO = Regex("""(\d{4})-(\d{2})-(\d{2})""")
    }
}
