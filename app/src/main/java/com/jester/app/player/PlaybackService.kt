package com.jester.app.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.jester.app.PlayerActivity
import com.jester.app.R
import com.jester.app.data.Repository

/** Toca em segundo plano; o Media3 cuida da notificação, tela de bloqueio, fones e foco de áudio. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private val repo by lazy { Repository.get(this) }
    private val favoriteListener: () -> Unit = { updateButtons() }
    private var shownFavorite: Boolean? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        SavedQueue.load(this)?.let { saved ->
            player.setMediaItems(saved.items.map(::playable), saved.index, saved.positionMs)
            player.shuffleModeEnabled = saved.shuffle
            player.repeatMode = saved.repeat
            // Sem prepare(): a fila aparece pausada e só carrega quando o usuário der play.
        }

        var failures = 0
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) failures = 0
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED
                    )
                ) SavedQueue.save(this@PlaybackService, player)
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) updateButtons()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // Arquivo apagado ou corrompido: segue para a próxima em vez de travar a fila.
                failures++
                if (failures < player.mediaItemCount && player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE) {
                    player.seekToNextMediaItem()
                    player.prepare()
                }
            }
        })

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_stat_jester) }
        )
        session = MediaSession.Builder(this, player)
            .setCallback(Callback())
            .setSessionActivity(
                PendingIntent.getActivity(
                    this, 0,
                    Intent(this, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()
        updateButtons()
        repo.favoriteListeners += favoriteListener
    }

    /** Coração e fechar, ao lado dos controles na notificação e na tela de bloqueio. */
    private fun updateButtons() {
        val session = session ?: return
        val favorite = session.player.currentMediaItem?.path?.let { repo.isFavorite(it) } ?: false
        if (favorite == shownFavorite) return
        shownFavorite = favorite
        session.setCustomLayout(
            listOf(
                CommandButton.Builder(if (favorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                    .setCustomIconResId(if (favorite) R.drawable.ic_heart else R.drawable.ic_heart_outline)
                    .setDisplayName(if (favorite) "Remover das favoritas" else "Favoritar")
                    .setSessionCommand(FAVORITE)
                    .build(),
                CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setCustomIconResId(R.drawable.ic_close)
                    .setDisplayName("Fechar")
                    .setSessionCommand(CLOSE)
                    .build()
            )
        )
    }

    /** Parar o player tira a notificação; a fila e o ponto da música ficam guardados. */
    private fun close() {
        val player = session?.player ?: return
        SavedQueue.save(this, player)
        player.pause()
        player.stop()
        stopSelf()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        repo.favoriteListeners -= favoriteListener
        session?.run {
            SavedQueue.save(this@PlaybackService, player)
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private inner class Callback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(FAVORITE).add(CLOSE).build()
                )
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                FAVORITE.customAction ->
                    session.player.currentMediaItem?.path?.takeIf { it.isNotEmpty() }?.let { repo.toggleFavorite(it) }
                CLOSE.customAction -> close()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        /** A tela manda só o id (o endereço da música no MediaStore); aqui ele vira algo tocável. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(
                mediaItems.filter { it.mediaId.startsWith("content://media/") }.map(::playable).toMutableList()
            )

        /** Play do fone com o app fechado: volta de onde parou. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = SavedQueue.load(this@PlaybackService)
                ?: return Futures.immediateFailedFuture(IllegalStateException("Nenhuma fila salva"))
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(saved.items.map(::playable), saved.index, saved.positionMs)
            )
        }
    }
}

private val FAVORITE = SessionCommand("com.jester.app.FAVORITE", Bundle.EMPTY)
private val CLOSE = SessionCommand("com.jester.app.CLOSE", Bundle.EMPTY)

private fun playable(item: MediaItem): MediaItem = item.buildUpon().setUri(item.mediaId).build()
