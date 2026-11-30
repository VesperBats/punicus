package eth.serotine.domain.model

/**
 * A block as a row of the Activity names it: its [number] and, where the row says it, its [hash] (`0x` and 64
 * lower-case hex digits), which a time for it must be of ([eth.serotine.domain.repository.BlockTimes]).
 */
data class BlockRef(val number: Long, val hash: String?) {
    init {
        require(number >= 0) { "a block number is never negative" }
    }
}
