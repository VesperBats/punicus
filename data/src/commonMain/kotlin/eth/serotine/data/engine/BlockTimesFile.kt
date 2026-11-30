package eth.serotine.data.engine

import eth.serotine.data.files.VersionedJsonFile
import eth.serotine.data.files.VersionedJsonFile.Decision
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The block headers [EngineBlockTimes] read for one network, kept in the file at [path] (a [VersionedJsonFile]): each
 * block's hash and time, and whether it was finalized when read, so that a block is read once ever. Public chain data
 * only. At most [maxKept] blocks are kept ([MAX_KEPT]; fewer in tests), the oldest dropped first. A file that cannot
 * be read keeps and gives nothing; a damaged one is set aside as every [VersionedJsonFile] is. File work runs on
 * [dispatcher]. Never throws.
 */
internal class BlockTimesFile(
    path: String,
    dispatcher: CoroutineDispatcher,
    private val maxKept: Int = MAX_KEPT,
) {
    init {
        require(maxKept > 0) { "maxKept must be positive" }
    }

    private val file = VersionedJsonFile(
        path,
        dispatcher,
        what = "block times",
        formatVersion = FORMAT_VERSION,
        empty = emptyMap<Long, KeptHeader>(),
        decode = { _, text ->
            JSON.decodeFromString(StoredFile.serializer(), text).blocks.associate {
                require(it.block >= 0 && it.timestamp >= 0 && HASH.matches(it.hash)) { "not a block's header" }
                it.block to KeptHeader(it.hash, it.timestamp, it.final)
            }
        },
        encode = { headers ->
            val blocks = headers.entries.sortedBy { it.key }.map { (block, header) ->
                StoredHeader(block, header.hash, header.timestamp, header.final)
            }
            JSON.encodeToString(StoredFile.serializer(), StoredFile(FORMAT_VERSION, blocks))
        },
    )

    /** Every header kept, by block; null when the file cannot be read. */
    suspend fun read(): Map<Long, KeptHeader>? = file.change(notSaved = null) { Decision(it) }

    /** Keeps [header] as [block]'s, in place of one kept before; false when it could not be written. */
    suspend fun keep(block: Long, header: KeptHeader): Boolean = file.change(notSaved = false) { headers ->
        if (headers[block] == header) return@change Decision(true)
        val next = headers + (block to header)
        Decision(true, if (next.size <= maxKept) next else next.entries.sortedByDescending { it.key }
            .take(maxKept).associate { it.key to it.value })
    }

    @Serializable
    private class StoredFile(val version: Int, val blocks: List<StoredHeader> = emptyList())

    @Serializable
    private class StoredHeader(val block: Long, val hash: String, val timestamp: Long, val final: Boolean)

    internal companion object {
        const val FORMAT_VERSION = 1

        /** About a megabyte of file: far more blocks than an Activity lists. */
        const val MAX_KEPT = 10_000

        private val JSON = Json { encodeDefaults = true }
        private val HASH = Regex("^0x[0-9a-f]{64}$")
    }
}
