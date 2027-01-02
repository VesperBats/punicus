package eth.serotine.data.engine

import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [DnsTxtMessage] on response messages built by hand. */
class DnsTxtMessageTest {

    @Test
    fun `a record's segments are joined in order`() {
        assertEquals(listOf("enrtree-branch:AAA,BBB"), DnsTxtMessage.records(message(txt("enrtree-branch:", "AAA,BBB"))))
    }

    @Test
    fun `a character split between two segments is read whole`() {
        val bytes = "é".encodeToByteArray()
        val data = byteArrayOf(1, bytes[0], 1, bytes[1])
        assertEquals(listOf("é"), DnsTxtMessage.records(message(answer(DnsTxtMessage.TYPE_TXT, data))))
    }

    @Test
    fun `every TXT answer is read and other types are skipped`() {
        val message = message(txt("first"), answer(type = 5, data = byteArrayOf(1, 2, 3, 4)), txt("second"))
        assertEquals(listOf("first", "second"), DnsTxtMessage.records(message))
    }

    @Test
    fun `an answer may name its owner in full`() {
        val owner = NAME
        assertEquals(listOf("full"), DnsTxtMessage.records(message(txt("full", owner = owner))))
    }

    @Test
    fun `a message cut anywhere yields the whole records before the cut`() {
        val first = message(txt("kept"))
        val both = message(txt("kept"), txt("lost"))
        for (size in both.indices) {
            val expected = if (size >= first.size) listOf("kept") else emptyList()
            assertEquals(expected, DnsTxtMessage.records(both.copyOf(size)), "cut at $size")
        }
    }

    @Test
    fun `no answer is no record`() {
        assertEquals(emptyList(), DnsTxtMessage.records(message()))
        assertEquals(listOf(""), DnsTxtMessage.records(message(answer(DnsTxtMessage.TYPE_TXT, ByteArray(0)))))
    }

    @Test
    fun `the truncation bit is read`() {
        val message = message(txt("x"))
        assertFalse(DnsTxtMessage.truncated(message))
        message[2] = (message[2].toInt() or 0x02).toByte()
        assertTrue(DnsTxtMessage.truncated(message))
        assertFalse(DnsTxtMessage.truncated(ByteArray(1)))
    }

    /** A response with one question, for [NAME], and [answers]. */
    private fun message(vararg answers: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, answers.size.toByte(), 0, 0, 0, 0))
        write(NAME)
        write(byteArrayOf(0, DnsTxtMessage.TYPE_TXT.toByte(), 0, 1))
        answers.forEach { write(it) }
    }.toByteArray()

    private fun txt(vararg segments: String, owner: ByteArray = POINTER): ByteArray {
        val data = segments.fold(ByteArray(0)) { all, segment ->
            all + segment.length.toByte() + segment.encodeToByteArray()
        }
        return answer(DnsTxtMessage.TYPE_TXT, data, owner)
    }

    private fun answer(type: Int, data: ByteArray, owner: ByteArray = POINTER): ByteArray =
        owner + byteArrayOf(0, type.toByte(), 0, 1, 0, 0, 0, 0, 0, data.size.toByte()) + data

    private companion object {
        /** `a.example`. */
        val NAME = byteArrayOf(1, 'a'.code.toByte(), 7) + "example".encodeToByteArray() + 0

        /** The compression pointer to the question's name. */
        val POINTER = byteArrayOf(0xC0.toByte(), 12)
    }
}
