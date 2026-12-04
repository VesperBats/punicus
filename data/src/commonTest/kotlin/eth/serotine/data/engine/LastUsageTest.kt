package eth.serotine.data.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A failed read of a running light client's counters, held to the last answer of the same handle. */
class LastUsageTest {

    private class Handle

    @Test
    fun aFailedReadGivesTheSameHandlesLastAnswer() {
        val usage = LastUsage<Handle, Long>()
        val handle = Handle()
        assertNull(usage.read(handle) { null }, "nothing answered yet")
        assertEquals(500L, usage.read(handle) { 500L })
        assertEquals(500L, usage.read(handle) { null })
        assertEquals(620L, usage.read(handle) { 620L })
    }

    @Test
    fun aNewHandleStartsWithNothingHeld() {
        val usage = LastUsage<Handle, Long>()
        usage.read(Handle()) { 500L }
        assertNull(usage.read(Handle()) { null })
    }
}
