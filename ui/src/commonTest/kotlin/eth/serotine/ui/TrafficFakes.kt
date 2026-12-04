package eth.serotine.ui

import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.DayTraffic
import eth.serotine.domain.model.LocalDay
import eth.serotine.domain.model.TrafficSource
import eth.serotine.domain.repository.TrafficCounterReads
import eth.serotine.domain.repository.TrafficLedger
import eth.serotine.domain.repository.TrafficScreenSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** [TrafficScreenSetting] in memory; [failSaves] makes every save fail. */
internal class MemoryTrafficScreen(enabled: Boolean = false) : TrafficScreenSetting {
    val enabled = MutableStateFlow(enabled)
    var failSaves = false

    override fun observe(): Flow<Boolean> = enabled

    override suspend fun set(enabled: Boolean): Boolean {
        if (failSaves) return false
        this.enabled.value = enabled
        return true
    }
}

/** Byte counters whose [counts] the test sets. */
internal class FakeTrafficCounters(var counts: Map<TrafficSource, ByteCount> = emptyMap()) : TrafficCounterReads {
    override suspend fun read(): Map<TrafficSource, ByteCount> = counts
}

/** [TrafficLedger] in memory, as the port's contract says one behaves. */
internal class MemoryTrafficLedger : TrafficLedger {
    val days = MutableStateFlow<Map<LocalDay, Map<TrafficSource, DayTraffic>>>(emptyMap())

    override suspend fun add(day: LocalDay, bytes: Map<TrafficSource, ByteCount>, metered: Boolean) {
        val sources = days.value[day].orEmpty().toMutableMap()
        bytes.forEach { (source, count) ->
            val moved = DayTraffic(count, if (metered) count else ByteCount.ZERO)
            sources[source] = sources[source]?.plus(moved) ?: moved
        }
        days.value = days.value + (day to sources)
    }

    override fun observe(): Flow<Map<LocalDay, Map<TrafficSource, DayTraffic>>> = days

    override suspend fun flush() = Unit
}
