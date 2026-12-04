package eth.serotine.data.traffic

import eth.serotine.domain.model.AppService
import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.LocalDay
import eth.serotine.domain.model.TrafficSource
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The app's own connections' counters, and the device's calendar. */
class AppTrafficCountersTest {

    @Test
    fun eachServiceCountsWhatItsAdapterAdds() = runTest {
        val counters = AppTrafficCounters()
        assertTrue(counters.read().isEmpty(), "nothing moved yet")

        counters.add(AppService.COW, sent = utf8Size("{\"a\":\"é\"}"))
        counters.add(AppService.COW, received = 100)
        counters.add(AppService.WALLETCONNECT, received = 3, sent = 4)
        counters.add(AppService.WALLETCONNECT, received = -5)

        assertEquals(
            mapOf<TrafficSource, ByteCount>(
                TrafficSource.App(AppService.COW) to ByteCount(100, 10),
                TrafficSource.App(AppService.WALLETCONNECT) to ByteCount(3, 4),
            ),
            counters.read(),
        )
    }

    @Test
    fun theCalendarNamesTheDayOfTheClock() {
        // Noon UTC on 2026-12-10 is that day in every time zone from UTC-11 to UTC+11.
        val noon = LocalDay.parse("2026-12-10")!!.epochDay * 86_400_000 + 12 * 3_600_000
        val day = DeviceCalendar { noon }.today()
        assertTrue(day.epochDay - LocalDay.parse("2026-12-10")!!.epochDay in -1L..1L)
    }
}
