package com.jester.app.share

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Erro com texto pronto para mostrar ao usuário. */
class ShareException(message: String) : Exception(message)

/** Transforma um vídeo do YouTube numa música em Music/Jester. Roda fora da thread principal. */
class Downloader(private val context: Context) {

    interface Progress {
        val cancelled: Boolean
        fun onDownload(percent: Int)
        fun onSaving(name: TrackName)
    }

    fun run(videoId: String, progress: Progress): Pair<TrackName, Uri> {
        if (!online()) throw ShareException("Sem internet. Conecte-se e compartilhe de novo.")
        val dir = File(context.cacheDir, "share/$videoId")
        dir.deleteRecursively()
        dir.mkdirs()
        try {
            YoutubeDL.init(context)
            updateExtractor(force = false)
            checkCancelled(progress)
            try {
                fetch(videoId, dir, progress)
            } catch (e: ShareException) {
                throw e
            } catch (e: YoutubeDL.CanceledException) {
                throw e
            } catch (e: Exception) {
                checkCancelled(progress)
                permanentReason(e.message.orEmpty())?.let { throw ShareException(it) }
                // O YouTube muda sem aviso: tenta de novo com a versão mais nova do extrator.
                updateExtractor(force = true)
                checkCancelled(progress)
                dir.listFiles()?.forEach { it.delete() }
                fetch(videoId, dir, progress)
            }
            checkCancelled(progress)
            return save(dir, progress)
        } catch (e: ShareException) {
            throw e
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: Exception) {
            checkCancelled(progress)
            android.util.Log.w("Jester", "Falha ao salvar $videoId", e)
            val message = e.message.orEmpty()
            throw ShareException(
                permanentReason(message) ?: when {
                    !online() -> "A internet caiu. Conecte-se e compartilhe de novo."
                    "No space left" in message || "ENOSPC" in message -> "Não há espaço livre no celular."
                    else -> "O YouTube recusou este vídeo agora. Tente de novo mais tarde."
                }
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun checkCancelled(progress: Progress) {
        if (progress.cancelled) throw YoutubeDL.CanceledException()
    }

    /**
     * Mantém o yt-dlp em dia: uma vez por dia ou quando um download falha.
     * Depois de uma falha passa a usar as versões diárias, onde as correções saem primeiro.
     */
    private fun updateExtractor(force: Boolean) {
        val prefs = context.getSharedPreferences("extractor", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("checked_at", 0) in 0 until DAY_MS) return
        val nightly = force || prefs.getBoolean("nightly", false)
        try {
            YoutubeDL.updateYoutubeDL(
                context,
                if (nightly) YoutubeDL.UpdateChannel.NIGHTLY else YoutubeDL.UpdateChannel.STABLE
            )
            prefs.edit().putLong("checked_at", now).putBoolean("nightly", nightly).apply()
        } catch (e: Exception) {
            // Sem atualização, segue com a versão que já está no celular.
            android.util.Log.w("Jester", "Extrator não atualizado", e)
        }
    }

    private fun fetch(videoId: String, dir: File, progress: Progress) {
        val request = YoutubeDLRequest(YouTubeLink.watchUrl(videoId)).apply {
            addOption("-f", "bestaudio[ext=m4a]/bestaudio[acodec^=mp4a]/best[ext=mp4]")
            addOption("-o", File(dir, "audio.%(ext)s").absolutePath)
            addOption("--no-playlist")
            addOption("--no-mtime")
            addOption("--write-info-json")
            addOption("--write-thumbnail")
            addOption("--match-filter", "!is_live & !is_upcoming")
            addOption("--fixup", "never")
            addOption("--socket-timeout", "20")
            addOption("--retries", "3")
        }
        YoutubeDL.execute(request, videoId) { percent, _, _ ->
            if (progress.cancelled) YoutubeDL.destroyProcessById(videoId)
            else if (percent >= 0) progress.onDownload(percent.toInt().coerceIn(0, 100))
        }
        checkCancelled(progress)
        // O filtro faz o yt-dlp terminar sem erro e sem arquivo.
        if (audioFile(dir) == null) throw ShareException("Transmissões ao vivo não podem ser salvas.")
    }

    private fun audioFile(dir: File) = dir.listFiles()?.find { it.name == "audio.m4a" || it.name == "audio.mp4" }

    private fun permanentReason(error: String): String? = when {
        "Private video" in error -> "Este vídeo é privado."
        "confirm your age" in error -> "Este vídeo tem restrição de idade."
        "members-only" in error || "Join this channel" in error -> "Este vídeo é só para membros do canal."
        "in your country" in error -> "Este vídeo não está disponível no Brasil."
        "removed by" in error || "has been terminated" in error || "no longer available" in error ->
            "Este vídeo não existe mais."
        else -> null
    }

    private fun save(dir: File, progress: Progress): Pair<TrackName, Uri> {
        val info = JSONObject(File(dir, "audio.info.json").readText())
        fun field(key: String) = if (info.isNull(key)) "" else info.optString(key)
        val name = TrackName.of(
            videoTitle = field("title"),
            channel = field("channel").ifEmpty { field("uploader") },
            track = field("track"),
            artist = field("artist")
        )
        progress.onSaving(name)

        val plain = File(dir, "plain.m4a")
        val durationMs = extractAudio(audioFile(dir)!!, plain)
        val tagged = File(dir, "tagged.m4a")
        Mp4Tagger.tag(plain, tagged, name.title, name.artist, cover(dir))
        checkCancelled(progress)
        return name to publish(tagged, name, durationMs)
    }

    /** Copia só a trilha de áudio, sem recomprimir. Devolve a duração. */
    private fun extractAudio(input: File, output: File): Long {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(input.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            } ?: throw IOException("Vídeo sem áudio")
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val out = muxer.addTrack(format)
            muxer.start()
            val maxSize = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
            val buffer = ByteBuffer.allocate(maxOf(maxSize, 256 * 1024))
            val sample = MediaCodec.BufferInfo()
            var last = 0L
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                last = extractor.sampleTime
                sample.set(0, size, last, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                muxer.writeSampleData(out, buffer, sample)
                extractor.advance()
            }
            muxer.stop()
            return last / 1000
        } finally {
            muxer?.release()
            extractor.release()
        }
    }

    /** Miniatura do vídeo cortada em quadrado; em vídeos de música é exatamente a capa do disco. */
    private fun cover(dir: File): ByteArray? {
        val image = dir.listFiles()?.find { it.name.startsWith("audio.") && it.extension.lowercase() in setOf("webp", "jpg", "jpeg", "png") }
            ?: return null
        val full = BitmapFactory.decodeFile(image.absolutePath) ?: return null
        val side = minOf(full.width, full.height)
        val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
        val scaled = if (side > 720) Bitmap.createScaledBitmap(square, 720, 720, true) else square
        return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    private fun publish(file: File, name: TrackName, durationMs: Long): Uri =
        if (Build.VERSION.SDK_INT >= 29) publishScoped(file, name, durationMs) else publishLegacy(file, name)

    private fun publishScoped(file: File, name: TrackName, durationMs: Long): Uri {
        if (Build.VERSION.SDK_INT < 29) throw IllegalStateException()
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "${name.fileName}.m4a")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Jester")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
            if (Build.VERSION.SDK_INT == 29) {
                // Do Android 11 em diante estes campos são lidos do próprio arquivo.
                put(MediaStore.Audio.Media.TITLE, name.title)
                put(MediaStore.Audio.Media.ARTIST, name.artist)
                put(MediaStore.Audio.Media.DURATION, durationMs)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("MediaStore recusou o arquivo")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("Sem acesso ao arquivo")).use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private fun publishLegacy(file: File, name: TrackName): Uri {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Jester")
        dir.mkdirs()
        val target = generateSequence(0) { it + 1 }
            .map { File(dir, if (it == 0) "${name.fileName}.m4a" else "${name.fileName} ($it).m4a") }
            .first { !it.exists() }
        file.copyTo(target)
        val done = CountDownLatch(1)
        var scanned: Uri? = null
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("audio/mp4")) { _, uri ->
            scanned = uri
            done.countDown()
        }
        done.await(20, TimeUnit.SECONDS)
        return scanned ?: throw IOException("Arquivo salvo, mas não indexado")
    }

    private fun online(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
