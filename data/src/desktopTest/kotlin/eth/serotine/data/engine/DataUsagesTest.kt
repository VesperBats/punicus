package eth.serotine.data.engine

import eth.serotine.domain.model.ByteCount
import eth.serotine.domain.model.Network
import eth.serotine.domain.model.TrafficLayer
import eth.serotine.domain.model.TrafficSource
import eth.serotine.domain.repository.ConnectionCost
import io.myotis.api.DataUsage
import io.myotis.api.NetworkMetering
import kotlin.test.Test
import kotlin.test.assertEquals

/** The engine's byte counts and metering, as the Traffic tab takes and gives them. */
class DataUsagesTest {

    @Test
    fun eachLayersBytesAreItsNetworksSource() {
        val usage = DataUsage(40, 6, 10, 2, 30, 4, "2026-12-10", 400, 60, 0, 0)
        assertEquals(
            mapOf<TrafficSource, ByteCount>(
                TrafficSource.Engine(Network.GNOSIS, TrafficLayer.EL) to ByteCount(10, 2),
                TrafficSource.Engine(Network.GNOSIS, TrafficLayer.CL) to ByteCount(30, 4),
            ),
            trafficOf(Network.GNOSIS, usage),
        )
    }

    @Test
    fun aNegativeCountReadsAsNothingAndNeverThrows() {
        val usage = DataUsage(0, 0, -1, 2, 3, -4, "", 0, 0, 0, 0)
        assertEquals(
            ByteCount(0, 2),
            trafficOf(Network.ETHEREUM, usage)[TrafficSource.Engine(Network.ETHEREUM, TrafficLayer.EL)],
        )
    }

    @Test
    fun aCostThePlatformDoesNotReportIsUnknownToTheEngine() {
        assertEquals(NetworkMetering.METERED, ConnectionCost.METERED.metering())
        assertEquals(NetworkMetering.UNMETERED, ConnectionCost.UNMETERED.metering())
        assertEquals(NetworkMetering.UNKNOWN, ConnectionCost.NOT_REPORTED.metering())
    }
}
