package eth.serotine.data.engine

import eth.serotine.domain.model.Address

/** A [TransactingChain] whose answers a test sets; the [VerifiedChain] part is [base]'s. */
internal class FakeTransactingChain(val base: FakeChain = FakeChain()) : TransactingChain, VerifiedChain by base {
    var nonce: Long? = null
    var feeHistory: String? = null
    var estimate: EstimateAnswer = EstimateAnswer.Unavailable()
    var call: CallOutcome? = null
    var send: SendAnswer = SendAnswer.Unavailable(null)
    var receipt: String? = null
    var name: NameAnswer = NameAnswer(null, -1, verified = false, error = "not set")
    var reverse: ReverseNameAnswer = ReverseNameAnswer(null, -1, verified = false, error = "not set")
    val sent = mutableListOf<ByteArray>()
    var asked = 0
    val resolved = mutableListOf<String>()
    var failure: Throwable? = null

    override fun pendingNonce(address: Address): Long? = answer { nonce }

    var mined: Long? = null

    /** The block the mined count is of, and its time as the proof has it; unset, the head's and none. */
    var minedAt: Long? = null
    var minedTime: Long? = null

    /** Blocks that were heads recently, with their times. */
    val headTimes = mutableMapOf<Long, Long>()

    override fun headTime(number: Long): Long? = headTimes[number]

    override fun minedNonce(address: Address): MinedCount? = answer {
        val block = minedAt ?: (base.snapshot as EngineSnapshot.Running).headBlock
        mined?.let { MinedCount(it, block, minedTime) }
    }

    /** What each fee history read answers; unset, [feeHistory]. */
    var feeAnswer: (() -> String?)? = null

    override fun feeHistory(blocks: Int, percentiles: DoubleArray): String? =
        answer { feeAnswer?.invoke() ?: feeHistory.takeIf { feeAnswer == null } }

    override fun estimateGas(from: Address, to: Address, valueWei: String, data: ByteArray): EstimateAnswer =
        answer { estimate }

    override fun callFrom(from: Address, to: Address, valueWei: String, data: ByteArray): CallOutcome? = answer { call }

    override fun sendRaw(raw: ByteArray): SendAnswer = answer {
        sent += raw
        send
    }

    override fun receipt(hash: String): String? = answer { receipt }

    /** What each trace answers, and the blocks traces were asked at. */
    var trace: TraceAnswer = TraceAnswer.NoTracer
    val tracedAt = mutableListOf<Long>()

    override fun traceCall(from: Address, to: Address, valueWei: String, data: ByteArray, block: Long): TraceAnswer = answer {
        tracedAt += block
        trace
    }

    /** What `getBlockByNumber` with full transactions answers, by block; unset, no answer. */
    val bodies = mutableMapOf<Long, String>()
    val bodiesAsked = mutableListOf<Long>()

    override fun blockWithTransactions(number: Long): String? = answer {
        bodiesAsked += number
        bodies[number]
    }

    override fun reverseName(addressHex: String): ReverseNameAnswer = answer { reverse }

    override fun resolveName(name: String): NameAnswer = answer {
        resolved += name
        this.name
    }

    private fun <T> answer(value: () -> T): T {
        asked++
        failure?.let { throw it }
        return value()
    }
}
