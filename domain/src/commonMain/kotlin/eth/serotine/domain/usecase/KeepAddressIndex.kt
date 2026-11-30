package eth.serotine.domain.usecase

import eth.serotine.domain.model.AccountId
import eth.serotine.domain.model.AddressIndexImporters
import eth.serotine.domain.model.AddressIndexCoverage
import eth.serotine.domain.model.AddressIndexEntry
import eth.serotine.domain.model.AddressIndexRow
import eth.serotine.domain.model.BlockRef
import eth.serotine.domain.repository.AccountList
import eth.serotine.domain.repository.AccountRepository
import eth.serotine.domain.repository.AddressIndexArchive
import eth.serotine.domain.repository.KeptAddressIndex
import kotlinx.coroutines.flow.first

/**
 * Keeps an account's addr1 history between runs of the app, and gives it back (owner's request, 2026-11-25: "Make the
 * downloaded list persistent. The results will never change. So it's ok to store them locally. And prepend the
 * newest txs on the next displaying of the screen"; `.claude/rules/data-sources.md`, *The history may also take the
 * addr1 index from Swarm*).
 *
 * - **Only what can no longer change is kept as an answer:** a row, or a contradiction, against a block the beacon
 *   chain had finalized. A verdict against a block not final yet may still be undone by a reorganisation: the list's
 *   top is kept below its block, so that the index is read there again, and a reorganisation's corrected entries
 *   with it.
 * - **Each entry by itself**, a row, left out for good, or waiting for its check, so that a later read neither checks
 *   nor counts it again ([AddressIndexResume.known]), and the ranges a read could not get, to be read again.
 * - **Only the pinned key's.** A list resting on any other key than the one [pinned] for its account's network is
 *   never kept, and one kept under another key (a release that pins a new one) is never given back: the list starts
 *   again from the index.
 * - **Only an account of the wallet's**, written under the app's [changes]: a page an Activity still finishes after
 *   the account's removal writes nothing back ([RemoveAccount] forgets it under the same [changes]).
 * - **Nothing is taken on the archive's word but what was verified here before**: a kept row was the engine's
 *   verdict on a finalized block. A row's detail checks its entry again, as before.
 */
class KeepAddressIndex(
    private val archive: AddressIndexArchive,
    /** The wallet's accounts: a list is written only for one of them. */
    private val accounts: AccountRepository,
    /** The app's one [WalletChanges]: a list is never written between a removal's read and its end. */
    private val changes: WalletChanges,
    /** The importer keys pinned in the release: on each network, the one key whose list may be kept and given back. */
    private val pinned: AddressIndexImporters,
) {
    /** What is kept of [account]'s history, under the pinned key; null when nothing is, or it can't be read. */
    suspend fun restore(account: AccountId): AddressIndexResume? {
        val kept = archive.read(account) ?: return null
        if (kept.coverage.importer != pinned.of(account.network)) return null
        return AddressIndexResume(kept, kept.next?.let { AddressIndexContinuation(account, it) })
    }

    /**
     * Keeps [account]'s history as read so far: [coverage] at the newest read, [top] the newest block it was read
     * through, its verified [rows], the entries waiting for a check ([recheck]), those left out for good ([out]), the
     * entries whose verdict rests on a block not final yet ([notFinal]: the top is kept below them), the ranges a
     * read could not get ([unread]), and [next], where the older pages go on (null: the end of the index's coverage).
     * False when nothing was kept: a list resting on another key, an account no longer in the wallet (or a list of
     * accounts that cannot be read), nothing final to keep, or the archive not written. [next] of another account is
     * the caller's error and throws.
     */
    suspend fun keep(
        account: AccountId,
        coverage: AddressIndexCoverage,
        top: Long,
        rows: List<AddressIndexRow>,
        recheck: List<AddressIndexEntry>,
        out: AddressIndexLeftOutEntries,
        notFinal: List<AddressIndexEntry>,
        unread: List<LongRange>,
        next: AddressIndexContinuation?,
    ): Boolean {
        require(next == null || next.account == account) { "a continuation of another account's history" }
        if (coverage.importer != pinned.of(account.network)) return false
        // Below every verdict that may still be undone, so that the index is read there again.
        val unsettled = (rows.filterNot { it.final }.map { it.entry.block } + notFinal.map { it.block }).minOrNull()
        val keptTop = unsettled?.let { minOf(top, it - 1) } ?: top
        if (keptTop < 0) return false
        val final = rows.filter { it.final }
            .distinctBy { it.entry.block to it.entry.slot }
            .sortedWith(compareByDescending<AddressIndexRow> { it.entry.block }.thenByDescending { it.entry.slot })
        // Each entry once: a row, else left out for good, else waiting.
        val taken = final.mapTo(HashSet()) { it.entry.block to it.entry.slot }
        fun List<AddressIndexEntry>.fresh() = distinctBy { it.block to it.slot }
            .filter { taken.add(it.block to it.slot) }
        val unverified = out.unverified.fresh()
        val contradicted = out.contradicted.fresh()
        val traceOnly = out.traceOnly.fresh()
        val waiting = recheck.fresh()
        fun kept(rows: List<AddressIndexRow>) = KeptAddressIndex(
            coverage = coverage,
            top = keptTop,
            rows = rows,
            recheck = waiting,
            unverified = unverified,
            contradicted = contradicted,
            traceOnly = traceOnly,
            unread = unread.mapNotNull { range ->
                (range.first..minOf(range.last, keptTop)).takeUnless { it.isEmpty() }
            }.distinct(),
            next = next?.cursor,
        )
        return changes.serialized(keys = false) {
            if (!inWallet(account)) return@serialized false
            // A row's time learned from its block's header since ([date]) stays with it.
            val dated = archive.read(account)?.rows.orEmpty()
                .mapNotNull { row -> row.blockTimestamp?.let { row.datedKey to it } }
                .toMap()
            archive.write(
                account,
                kept(final.map { row -> row.takeIf { it.blockTimestamp != null } ?: row.dated(dated[row.datedKey]) }),
            )
        }
    }

    /**
     * Writes the verified [times] of their blocks into the rows kept of [account]'s history that have none (an engine
     * that reported none with its rows), each only for its very block, by hash: a row stays dated after the next
     * start. A row the engine dated keeps its time. Returns the blocks of [times] whose kept rows are all dated now,
     * written or dated before; none when no list is kept under the pinned key, the account is no longer in the
     * wallet, or the archive was not written. A block no kept row names is not among them: its row may be kept later.
     */
    suspend fun date(account: AccountId, times: Map<BlockRef, Long>): Set<BlockRef> {
        if (times.isEmpty()) return emptySet()
        return changes.serialized(keys = false) {
            val kept = archive.read(account) ?: return@serialized emptySet()
            if (kept.coverage.importer != pinned.of(account.network)) return@serialized emptySet()
            var changed = false
            val rows = kept.rows.map { row ->
                if (row.blockTimestamp != null) return@map row
                val time = times[row.datedKey] ?: return@map row
                changed = true
                row.copy(blockTimestamp = time)
            }
            val named = rows.mapTo(HashSet()) { it.datedKey }.filterTo(HashSet()) { it in times }
            when {
                !changed -> named
                inWallet(account) && archive.write(account, kept.copy(rows = rows)) -> named
                else -> emptySet()
            }
        }
    }

    /** Whether [account] is one of the wallet's: false too when the list of accounts cannot be read. */
    private suspend fun inWallet(account: AccountId): Boolean =
        (accounts.observeAccounts().first() as? AccountList.Loaded)?.accounts?.any { it.id == account } == true

    /** This row's block, as a time learned for it is kept by: its number and its hash. */
    private val AddressIndexRow.datedKey: BlockRef
        get() = BlockRef(entry.block, blockHash)

    /** This row with [time] as its block's, when there is one. */
    private fun AddressIndexRow.dated(time: Long?): AddressIndexRow = time?.let { copy(blockTimestamp = it) } ?: this

    /**
     * Keeps nothing more of [account]'s history: on the checkpoint table's alarm, which withdraws the trust its rows
     * rest on (`.claude/rules/trust.md`, *The addr1 history*). False when what is kept could not be removed.
     */
    suspend fun forget(account: AccountId): Boolean = archive.forget(account)
}

/**
 * An account's addr1 history as [KeepAddressIndex] kept it: [kept], and [next], where its older pages go on (null:
 * the end of the index's coverage was reached).
 */
data class AddressIndexResume(val kept: KeptAddressIndex, val next: AddressIndexContinuation?) {
    /** The entries the kept list left out for good. */
    val out: AddressIndexLeftOutEntries
        get() = AddressIndexLeftOutEntries(kept.unverified, kept.contradicted, kept.traceOnly)

    /** What the kept list left out for good, as a list counts it. */
    val leftOut: AddressIndexLeftOut
        get() = out.counted
}
