package eth.serotine.data.engine

import kotlin.concurrent.Volatile

/**
 * The byte counts a light client's handle last answered, given again when a read of the same handle fails (a status
 * that throws or does not decode): a light client that runs on stays counting, so that a source left out of a reading
 * always means one that is not running, and a failed read never makes the recorder take the handle's whole counter
 * for a new one's (docs/network-traffic.md). A new handle (one started again) starts with nothing held.
 */
internal class LastUsage<H : Any, T : Any> {

    @Volatile
    private var last: Pair<H, T>? = null

    /** [fresh]'s answer for [handle], kept; or, when it has none, what the same handle answered last; else null. */
    fun read(handle: H, fresh: () -> T?): T? {
        fresh()?.let { usage ->
            last = handle to usage
            return usage
        }
        return last?.takeIf { it.first === handle }?.second
    }
}
