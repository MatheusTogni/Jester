package com.jester.app.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import java.util.concurrent.Executors

/** Músicas do celular lidas do MediaStore, mantidas em memória e recarregadas quando algo muda. */
object Library {

    @Volatile
    var songs: List<Song> = emptyList()
        private set

    @Volatile
    var byPath: Map<String, Song> = emptyMap()
        private set

    @Volatile
    var loaded = false
        private set

    private val listeners = LinkedHashSet<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var observing = false

    /** Permissão de leitura pedida em cada versão do Android. */
    val permission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(context: Context) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    /** Lê a biblioteca em segundo plano e avisa os ouvintes na thread principal. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        if (!hasPermission(app)) return
        if (!observing) {
            observing = true
            val reload = Runnable { refresh(app) }
            app.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true,
                object : ContentObserver(main) {
                    override fun onChange(selfChange: Boolean) {
                        // Uma varredura gera muitos avisos seguidos: espera acalmar.
                        main.removeCallbacks(reload)
                        main.postDelayed(reload, 700)
                    }
                }
            )
        }
        worker.execute {
            val fresh = try {
                query(app)
            } catch (_: Exception) {
                return@execute
            }
            main.post {
                val changed = !loaded || fresh != songs
                songs = fresh
                byPath = fresh.associateBy { it.path }
                loaded = true
                if (changed) listeners.toList().forEach { it() }
            }
        }
    }

    /** Fora da lista: áudios de conversa, gravações e sons curtos, que o Android também marca como música. */
    private fun isSong(path: String, durationMs: Long): Boolean {
        if ("/Music/Jester/" in path) return true
        return durationMs >= MIN_DURATION_MS && !CHAT_AUDIO.containsMatchIn(path) && !RECORDING.containsMatchIn(path)
    }

    private const val MIN_DURATION_MS = 30_000L
    private val CHAT_AUDIO = Regex("/(AUD|PTT)-\\d{8}-WA\\d+|/WhatsApp( Business)? Voice Notes/", RegexOption.IGNORE_CASE)
    private val RECORDING = Regex("/(Recordings?|Voice ?Recorder|Sound ?Recorder|Call ?Recordings?|Gravações)/", RegexOption.IGNORE_CASE)

    @Suppress("DEPRECATION") // DATA continua legível e é estável quando o MediaStore refaz os ids.
    private fun query(context: Context): List<Song> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED
        )
        val out = ArrayList<Song>()
        context.contentResolver.query(collection, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null)?.use { c ->
            while (c.moveToNext()) {
                val path = c.getString(1) ?: continue
                if (!isSong(path, c.getLong(5))) continue
                out += Song(
                    uri = ContentUris.withAppendedId(collection, c.getLong(0)),
                    path = path,
                    title = c.getString(2)?.takeIf { it.isNotBlank() } ?: path.substringAfterLast('/').substringBeforeLast('.'),
                    artist = c.getString(3)?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING } ?: "Artista desconhecido",
                    album = c.getString(4)?.takeIf { it != MediaStore.UNKNOWN_STRING }.orEmpty(),
                    durationMs = c.getLong(5),
                    addedAt = c.getLong(6)
                )
            }
        }
        return out
    }
}
