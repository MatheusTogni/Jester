package com.jester.app.share

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Grava título, artista e capa num M4A (o MediaMuxer do Android não sabe fazer isso).
 * As etiquetas ficam em `moov/udta/meta/ilst`, o formato do iTunes, que qualquer player lê.
 */
object Mp4Tagger {

    private class Box(val type: String, val start: Long, val size: Long)

    fun tag(input: File, output: File, title: String, artist: String, coverJpeg: ByteArray?) {
        RandomAccessFile(input, "r").use { file ->
            val boxes = topLevel(file)
            val moov = boxes.find { it.type == "moov" } ?: throw IOException("Arquivo sem moov")
            if (moov.size > 64L * 1024 * 1024) throw IOException("moov grande demais")
            val old = ByteArray(moov.size.toInt())
            file.seek(moov.start)
            file.readFully(old)

            val body = ByteArrayOutputStream()
            forEachBox(old, headerSize(old, 0), old.size) { type, start, end ->
                // Sai a etiqueta antiga (o MediaMuxer grava só a versão do Android).
                if (type != "udta" && type != "meta") body.write(old, start, end - start)
            }
            body.write(udta(title, artist, coverJpeg))
            val fresh = box("moov", body.toByteArray())

            // O que vem depois do moov muda de lugar, então os endereços do áudio andam junto.
            val moovEnd = moov.start + moov.size
            shiftOffsets(fresh, headerSize(fresh, 0), fresh.size, moovEnd, fresh.size - moov.size)

            output.outputStream().buffered().use { out ->
                copy(file, 0, moov.start, out)
                out.write(fresh)
                copy(file, moovEnd, file.length() - moovEnd, out)
            }
        }
    }

    private fun topLevel(file: RandomAccessFile): List<Box> {
        val boxes = ArrayList<Box>()
        var pos = 0L
        while (pos + 8 <= file.length()) {
            file.seek(pos)
            var size = file.readInt().toLong() and 0xFFFFFFFFL
            val type = ByteArray(4).also { file.readFully(it) }.toString(Charsets.ISO_8859_1)
            if (size == 1L) size = file.readLong()
            if (size == 0L) size = file.length() - pos
            if (size < 8 || pos + size > file.length()) throw IOException("MP4 inválido")
            boxes += Box(type, pos, size)
            pos += size
        }
        return boxes
    }

    private fun headerSize(data: ByteArray, at: Int) = if (ByteBuffer.wrap(data).getInt(at) == 1) 16 else 8

    private inline fun forEachBox(data: ByteArray, from: Int, to: Int, action: (type: String, start: Int, end: Int) -> Unit) {
        val buffer = ByteBuffer.wrap(data)
        var pos = from
        while (pos + 8 <= to) {
            var size = buffer.getInt(pos).toLong() and 0xFFFFFFFFL
            if (size == 1L && pos + 16 <= to) size = buffer.getLong(pos + 8)
            if (size == 0L) size = (to - pos).toLong()
            if (size < 8 || pos + size > to) throw IOException("MP4 inválido")
            action(String(data, pos + 4, 4, Charsets.ISO_8859_1), pos, pos + size.toInt())
            pos += size.toInt()
        }
    }

    private fun shiftOffsets(data: ByteArray, from: Int, to: Int, after: Long, delta: Long) {
        val buffer = ByteBuffer.wrap(data)
        forEachBox(data, from, to) { type, start, end ->
            val content = start + headerSize(data, start)
            when (type) {
                "trak", "mdia", "minf", "stbl" -> shiftOffsets(data, content, end, after, delta)
                "stco" -> for (i in 0 until buffer.getInt(content + 4)) {
                    val at = content + 8 + i * 4
                    val offset = buffer.getInt(at).toLong() and 0xFFFFFFFFL
                    if (offset >= after) buffer.putInt(at, (offset + delta).toInt())
                }
                "co64" -> for (i in 0 until buffer.getInt(content + 4)) {
                    val at = content + 8 + i * 8
                    val offset = buffer.getLong(at)
                    if (offset >= after) buffer.putLong(at, offset + delta)
                }
            }
        }
    }

    private fun udta(title: String, artist: String, cover: ByteArray?): ByteArray {
        var items = text("\u00A9nam", title)
        if (artist.isNotEmpty()) items += text("\u00A9ART", artist)
        if (cover != null) items += box("covr", data(13, cover))
        val handler = box(
            "hdlr",
            ByteArray(8) + "mdirappl".toByteArray(Charsets.ISO_8859_1) + ByteArray(9)
        )
        return box("udta", box("meta", ByteArray(4) + handler + box("ilst", items)))
    }

    private fun text(type: String, value: String) = box(type, data(1, value.toByteArray()))

    private fun data(kind: Int, payload: ByteArray) =
        box("data", ByteBuffer.allocate(8).putInt(kind).putInt(0).array() + payload)

    private fun box(type: String, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(content.size + 8)
        DataOutputStream(out).apply {
            writeInt(content.size + 8)
            write(type.toByteArray(Charsets.ISO_8859_1))
            write(content)
        }
        return out.toByteArray()
    }

    private fun copy(file: RandomAccessFile, from: Long, length: Long, out: java.io.OutputStream) {
        file.seek(from)
        val buffer = ByteArray(64 * 1024)
        var left = length
        while (left > 0) {
            val read = file.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (read < 0) throw IOException("Arquivo cortado")
            out.write(buffer, 0, read)
            left -= read
        }
    }
}
