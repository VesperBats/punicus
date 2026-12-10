package eth.serotine.data.traffic

import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone

/** The moment shifted by the device's time zone's offset from UTC at that moment, in whole days. */
internal actual fun localEpochDay(epochMillis: Long): Long {
    val moment = NSDate.dateWithTimeIntervalSince1970(epochMillis / 1_000.0)
    val offsetSeconds: Long = NSTimeZone.localTimeZone.secondsFromGMTForDate(moment)
    return (epochMillis + offsetSeconds * 1_000).floorDiv(MILLIS_PER_DAY)
}

private const val MILLIS_PER_DAY = 86_400_000L
