package com.jester.app

import com.jester.app.share.Mp4Tagger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class Mp4TaggerTest {

    private val audio = "AUDIO-DE-TESTE".toByteArray()

    private fun box(type: String, vararg content: ByteArray): ByteArray {
        val body = content.fold(ByteArray(0)) { a, b -> a + b }
        return ByteBuffer.allocate(8).putInt(body.size + 8).put(type.toByteArray()).array() + body
    }

    private fun moov(offset: Int, wide: Boolean): ByteArray {
        val table = if (wide) box("co64", ByteBuffer.allocate(16).putInt(0).putInt(1).putLong(offset.toLong()).array())
        else box("stco", ByteBuffer.allocate(12).putInt(0).putInt(1).putInt(offset).array())
        return box(
            "moov", box("mvhd", ByteArray(100)),
            box("trak", box("mdia", box("minf", box("stbl", table)))),
            box("meta", ByteArray(30))
        )
    }

    private fun check(moovFirst: Boolean, wide: Boolean) {
        val ftyp = box("ftyp", "M4A ".toByteArray(), ByteArray(4))
        val mdat = box("mdat", audio)
        val offset = ftyp.size + 8 + if (moovFirst) moov(0, wide).size else 0
        val moov = moov(offset, wide)
        val input = File.createTempFile("jester-in", ".m4a")
        val output = File.createTempFile("jester-out", ".m4a")
        try {
            input.writeBytes(ftyp + if (moovFirst) moov + mdat else mdat + moov)
            Mp4Tagger.tag(input, output, "Canção", "Artista", byteArrayOf(1, 2, 3))
            val bytes = output.readBytes()
            val latin = String(bytes, Charsets.ISO_8859_1)
            val at = latin.indexOf(if (wide) "co64" else "stco") + 12
            val buffer = ByteBuffer.wrap(bytes)
            val found = if (wide) buffer.getLong(at).toInt() else buffer.getInt(at)
            assertArrayEquals(audio, bytes.copyOfRange(found, found + audio.size))
            assertTrue(String(bytes, Charsets.UTF_8).contains("Canção"))
            assertTrue(latin.contains("covr"))
            // Os blocos de primeiro nível continuam fechando exatamente o arquivo.
            var pos = 0
            while (pos < bytes.size) pos += buffer.getInt(pos)
            assertEquals(bytes.size, pos)
        } finally {
            input.delete()
            output.delete()
        }
    }

    @Test fun `moov antes do audio corrige os enderecos`() = check(moovFirst = true, wide = false)
    @Test fun `moov antes do audio em 64 bits`() = check(moovFirst = true, wide = true)
    @Test fun `moov depois do audio nao mexe nos enderecos`() = check(moovFirst = false, wide = false)
}
