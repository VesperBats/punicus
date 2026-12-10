package eth.serotine.data.traffic

import eth.serotine.domain.model.LocalDay
import eth.serotine.domain.repository.LocalCalendar
import kotlin.time.Clock

/**
 * [LocalCalendar] on the device's clock and its time zone, looked up again at each call, so a
 * change of time zone moves the day at once. [nowMillis] is the clock but in tests.
 */
class DeviceCalendar(
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : LocalCalendar {
    override fun today(): LocalDay = LocalDay(localEpochDay(nowMillis()))
}

/** The local day of the moment [epochMillis], in the device's time zone, as days since 1970-01-01. */
internal expect fun localEpochDay(epochMillis: Long): Long
