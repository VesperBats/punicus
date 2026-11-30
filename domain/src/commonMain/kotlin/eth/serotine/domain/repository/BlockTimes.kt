package eth.serotine.domain.repository

import eth.serotine.domain.model.Network

/**
 * The port for when a block was produced, from its verified header: what dates a row of an account's Activity whose
 * log or addr1 entry came without its block's time (VesperBats/myotis#940). :data implements it over the Myotis
 * engine's verified `getBlockByNumber`, each block's answer read once and kept. Never throws, and never guesses: a
 * time is a verified header's, or none.
 */
interface BlockTimes {

    /**
     * When block [block] on [network] was produced (unix seconds), as its verified header says; null when no header
     * of it can be verified now (the light client not synced or asleep, no peer serving it, a block the engine cannot
     * verify at all, a [network] no adapter serves). Every argument is applied: the header must be block [block], and,
     * given a [blockHash] (`0x` and 64 lower-case hex digits), that very block, so that a block a reorganisation
     * replaced is never dated by the block that took its place; without one, only a block the beacon chain had
     * finalized when its header was read is dated. [mayRead] false: only a time kept from an earlier read is given,
     * and no header is read (the heavy downloads held off a metered connection). A null may become a time when asked
     * again later.
     */
    suspend fun timeOf(network: Network, block: Long, blockHash: String?, mayRead: Boolean = true): Long?

    /** Dates no block: a host whose engine reads no header (iOS for now). */
    object None : BlockTimes {
        override suspend fun timeOf(network: Network, block: Long, blockHash: String?, mayRead: Boolean): Long? = null
    }
}
