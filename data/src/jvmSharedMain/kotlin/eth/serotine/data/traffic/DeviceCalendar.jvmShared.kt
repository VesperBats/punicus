package eth.serotine.data.traffic

import java.time.Instant
import java.time.ZoneId

/** The device's default zone, read at each call (java.time, desugared or native from API 26 on). */
internal actual fun localEpochDay(epochMillis: Long): Long =
    Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
