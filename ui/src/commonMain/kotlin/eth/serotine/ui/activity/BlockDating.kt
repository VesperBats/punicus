package eth.serotine.ui.activity

import eth.serotine.domain.model.AddressIndexRow
import eth.serotine.domain.model.BlockRef
import eth.serotine.domain.usecase.IndexedEvent
import eth.serotine.domain.usecase.IndexedHistory
import eth.serotine.domain.usecase.SafeChainEvent
import eth.serotine.domain.usecase.TokenTransferEvent
import kotlin.jvm.JvmName

/*
 * Dating the rows that came without their block's time (a log from an engine that reports none with it, an addr1
 * entry the engine did not check) by their blocks' verified headers ([eth.serotine.domain.usecase.ObserveBlockTimes]):
 * once dated, a row is said and placed as one the engine dated. A time the engine reported always stands.
 */

/** The blocks of the events of this history, among those [which] picks, that came without their block's time. */
internal fun IndexedHistory<IndexedEvent>?.undatedBlocks(which: (IndexedEvent) -> Boolean = { true }): Set<BlockRef> =
    (this as? IndexedHistory.Read)?.events.orEmpty()
        .filter { it.blockTimestamp == null && which(it) }
        .mapTo(HashSet()) { BlockRef(it.blockNumber, it.blockHash) }

/** This Safe's history with each event that came without its block's time dated by [times], for its very block. */
internal fun IndexedHistory<SafeChainEvent>?.datedBy(times: Map<BlockRef, Long>): IndexedHistory<SafeChainEvent>? =
    dated(times) { event, time -> event.copy(blockTimestamp = time) }

/** This history of transfers with each one that came without its block's time dated by [times], for its very block. */
@JvmName("transfersDatedBy")
internal fun IndexedHistory<TokenTransferEvent>?.datedBy(
    times: Map<BlockRef, Long>,
): IndexedHistory<TokenTransferEvent>? = dated(times) { event, time -> event.copy(blockTimestamp = time) }

/** This row dated by [times] when it came without its block's time, for its very block (by hash). */
internal fun AddressIndexRow.datedBy(times: Map<BlockRef, Long>): AddressIndexRow = if (blockTimestamp != null) {
    this
} else {
    times[BlockRef(entry.block, blockHash)]?.let { copy(blockTimestamp = it) } ?: this
}

private fun <E : IndexedEvent> IndexedHistory<E>?.dated(
    times: Map<BlockRef, Long>,
    date: (E, Long) -> E,
): IndexedHistory<E>? {
    if (times.isEmpty()) return this
    val read = this as? IndexedHistory.Read ?: return this
    return read.copy(
        events = read.events.map { event ->
            if (event.blockTimestamp != null) return@map event
            times[BlockRef(event.blockNumber, event.blockHash)]?.let { date(event, it) } ?: event
        },
    )
}
