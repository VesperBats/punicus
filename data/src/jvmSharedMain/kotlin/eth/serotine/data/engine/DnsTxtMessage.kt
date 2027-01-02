package eth.serotine.data.engine

/**
 * Reads the TXT records out of a raw DNS response message (RFC 1035, section 4), for a platform that
 * hands the message back as it came ([android.net.DnsResolver.rawQuery]). Pure, and never throws: the
 * bytes come from the network, and a malformed tail ends the read with the records decoded before it.
 * What a record says is not trusted here or by its caller: the engine checks the signature of the
 * EIP-1459 tree the records make up.
 */
internal object DnsTxtMessage {

    /** TXT's IANA record type. `DnsResolver` has no constant for it. */
    const val TYPE_TXT = 16

    private const val HEADER_BYTES = 12

    /** An answer after its owner name: type, class, TTL, and the length of its data. */
    private const val RECORD_FIXED_BYTES = 10

    /** Whether the response says it was cut short, so that it is not the resolver's whole answer. */
    fun truncated(message: ByteArray): Boolean = message.size > 2 && message.u8(2) and 0x02 != 0

    /** One string per TXT answer, its segments joined in order; empty when [message] holds none. */
    fun records(message: ByteArray): List<String> {
        if (message.size < HEADER_BYTES) return emptyList()
        var position = HEADER_BYTES
        repeat(message.u16(4)) {
            position = message.afterName(position) + 4 // QTYPE and QCLASS
        }
        return buildList {
            repeat(message.u16(6)) {
                position = message.afterName(position)
                if (position + RECORD_FIXED_BYTES > message.size) return@buildList
                val type = message.u16(position)
                val start = position + RECORD_FIXED_BYTES
                val end = start + message.u16(position + 8)
                if (end > message.size) return@buildList
                if (type == TYPE_TXT) add(message.segments(start, end))
                position = end
            }
        }
    }

    /** The character strings between [start] and [end], each led by its length, joined. */
    private fun ByteArray.segments(start: Int, end: Int): String {
        val text = ArrayList<Byte>(end - start)
        var position = start
        while (position < end) {
            val from = position + 1
            val to = minOf(end, from + u8(position))
            for (index in from until to) text += this[index]
            position = to
        }
        return text.toByteArray().decodeToString()
    }

    /** The index after the name at [start], which may end in a compression pointer. */
    private fun ByteArray.afterName(start: Int): Int {
        var position = start
        while (position < size) {
            val length = u8(position)
            if (length == 0) return position + 1
            if (length and 0xC0 == 0xC0) return position + 2
            position += length + 1
        }
        return position
    }

    private fun ByteArray.u8(index: Int): Int = this[index].toInt() and 0xff

    private fun ByteArray.u16(index: Int): Int = (u8(index) shl 8) or u8(index + 1)
}
