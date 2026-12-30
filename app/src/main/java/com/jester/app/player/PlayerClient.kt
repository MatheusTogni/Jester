package com.jester.app.player

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.jester.app.data.Song

/** Ligação de uma tela com o [PlaybackService], aberta no onStart e fechada no onStop. */
class PlayerClient(private val context: Context, private val onChange: () -> Unit) {

    var player: MediaController? = null
        private set
    private val main = Handler(Looper.getMainLooper())
    private var future: ListenableFuture<MediaController>? = null
    private val pending = ArrayList<(MediaController) -> Unit>()

    fun connect() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val connecting = MediaController.Builder(context, token).buildAsync()
        future = connecting
        connecting.addListener({
            // Se a tela já saiu (ou reconectou), este controle não vale mais.
            if (future !== connecting || connecting.isCancelled) return@addListener
            val controller = try {
                connecting.get()
            } catch (_: Exception) {
                return@addListener
            }
            player = controller
            controller.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = onChange()
            })
            pending.toList().also { pending.clear() }.forEach { it(controller) }
            onChange()
        }, { main.post(it) })
    }

    fun release() {
        future?.let { MediaController.releaseFuture(it) }
        future = null
        player = null
        pending.clear()
    }

    private fun run(action: (MediaController) -> Unit) {
        val p = player
        if (p != null) action(p) else pending += action
    }

    /** [onStarted] roda depois que a fila já foi entregue ao serviço. */
    fun play(songs: List<Song>, index: Int, onStarted: () -> Unit = {}) = run { p ->
        if (index !in songs.indices) return@run
        p.shuffleModeEnabled = false
        p.setMediaItems(songs.map { it.toMediaItem() }, index, C.TIME_UNSET)
        p.prepare()
        p.play()
        onStarted()
    }

    /** Toque numa música da lista: se já é a que está tocando, continua do mesmo ponto. */
    fun open(songs: List<Song>, index: Int, onStarted: () -> Unit) = run { p ->
        val id = songs.getOrNull(index)?.uri?.toString() ?: return@run
        if (p.currentMediaItem?.mediaId != id) {
            play(songs, index, onStarted)
            return@run
        }
        val queue = List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId }
        if (queue != songs.map { it.uri.toString() }) {
            // Veio de outra lista: troca as músicas em volta, sem interromper a atual.
            val current = p.currentMediaItemIndex
            p.removeMediaItems(current + 1, p.mediaItemCount)
            p.removeMediaItems(0, current)
            p.addMediaItems(songs.drop(index + 1).map { it.toMediaItem() })
            p.addMediaItems(0, songs.take(index).map { it.toMediaItem() })
        }
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()
        p.play()
        onStarted()
    }

    fun shuffle(songs: List<Song>) = run { p ->
        if (songs.isEmpty()) return@run
        p.shuffleModeEnabled = true
        p.setMediaItems(songs.map { it.toMediaItem() }, songs.indices.random(), C.TIME_UNSET)
        p.prepare()
        p.play()
    }

    fun enqueue(song: Song) = run { p ->
        p.addMediaItem(song.toMediaItem())
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
    }

    fun toggle() = run { p ->
        if (p.isPlaying) {
            p.pause()
            return@run
        }
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition(0)
        p.play()
    }

    /** Tira da fila uma música que foi apagada do celular. */
    fun forget(song: Song) = run { p ->
        for (i in p.mediaItemCount - 1 downTo 0) {
            if (p.getMediaItemAt(i).mediaId == song.uri.toString()) p.removeMediaItem(i)
        }
    }
}
