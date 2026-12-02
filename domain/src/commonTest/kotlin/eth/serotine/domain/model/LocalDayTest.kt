package eth.serotine.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The calendar arithmetic behind the Traffic tab's week and month. */
class LocalDayTest {

    @Test
    fun theEpochIsAThursdayOnTheFirstOfJanuary1970() {
        val epoch = LocalDay(0)
        assertEquals("1970-01-01", epoch.toString())
        assertEquals(4, epoch.dayOfWeek)
        assertEquals(LocalDay(0), LocalDay.of(1970, 1, 1))
    }

    @Test
    fun aDayRoundTripsThroughItsDate() {
        // A leap day, the turn of a century that is a leap year, and days before the epoch.
        listOf("2024-02-29", "2000-03-01", "1969-12-31", "2026-12-31", "2100-02-28").forEach { text ->
            val day = LocalDay.parse(text)!!
            assertEquals(text, day.toString())
        }
        assertEquals(LocalDay.parse("2024-03-01")!!, LocalDay.parse("2024-02-29")!! + 1)
    }

    @Test
    fun aWeekStartsOnMonday() {
        // 2026-12-03 is a Thursday; its week started on Monday 2026-11-30.
        val thursday = LocalDay.parse("2026-12-03")!!
        assertEquals(4, thursday.dayOfWeek)
        assertEquals("2026-11-30", thursday.weekStart.toString())
        val monday = LocalDay.parse("2026-11-30")!!
        assertEquals(monday, monday.weekStart)
        val sunday = LocalDay.parse("2026-12-06")!!
        assertEquals(7, sunday.dayOfWeek)
        assertEquals(monday, sunday.weekStart)
        // Before the epoch too.
        assertEquals("1969-12-29", LocalDay(-1).weekStart.toString())
    }

    @Test
    fun aMonthStartsOnTheFirst() {
        assertEquals("2026-12-01", LocalDay.parse("2026-12-03")!!.monthStart.toString())
        assertEquals("2024-02-01", LocalDay.parse("2024-02-29")!!.monthStart.toString())
        assertEquals("1969-12-01", LocalDay(-1).monthStart.toString())
    }

    @Test
    fun onlyARealDateParses() {
        assertNull(LocalDay.parse("2026-02-30"))
        assertNull(LocalDay.parse("2026-13-01"))
        assertNull(LocalDay.parse("2026-1-01"))
        assertNull(LocalDay.parse("yesterday"))
        assertFailsWith<IllegalArgumentException> { LocalDay.of(2026, 0, 1) }
    }

    @Test
    fun aCounterThatWentDownCountsFromZero() {
        val earlier = ByteCount(100, 40)
        assertEquals(ByteCount(20, 5), ByteCount(120, 45).since(earlier))
        assertEquals(ByteCount(30, 50), ByteCount(30, 50).since(earlier), "started anew")
        assertEquals(ByteCount(7, 3), ByteCount(7, 3).since(null))
        assertFailsWith<IllegalArgumentException> { ByteCount(-1, 0) }
    }
}
