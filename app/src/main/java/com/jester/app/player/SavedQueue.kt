package com.jester.app.player

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.jester.app.data.Song
import org.json.JSONArray
import org.json.JSONObject

const val EXTRA_PATH = "path"

fun mediaItem(uri: String, title: String, artist: String, path: String): MediaItem =
    MediaItem.Builder()
        .setMediaId(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setExtras(Bundle().apply { putString(EXTRA_PATH, path) })
                .build()
        )
        .build()

fun Song.toMediaItem() = mediaItem(uri.toString(), title, artist, path)

val MediaItem.path: String get() = mediaMetadata.extras?.getString(EXTRA_PATH).orEmpty()

/** Última fila tocada, guardada para reabrir o app no mesmo ponto. */
class SavedQueue(
    val items: List<MediaItem>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: Int
) {
    companion object {
        private var lastItems: List<String> = emptyList()

        private fun prefs(context: Context) = context.getSharedPreferences("queue", Context.MODE_PRIVATE)

        fun save(context: Context, player: Player) {
            val edit = prefs(context).edit()
            // A lista só é regravada quando muda; posição e modos mudam toda hora.
            val ids = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
            if (ids != lastItems) {
                lastItems = ids
                val json = JSONArray()
                for (i in ids.indices) {
                    val item = player.getMediaItemAt(i)
                    json.put(
                        JSONObject()
                            .put("uri", item.mediaId)
                            .put("title", item.mediaMetadata.title?.toString().orEmpty())
                            .put("artist", item.mediaMetadata.artist?.toString().orEmpty())
                            .put("path", item.path)
                    )
                }
                edit.putString("items", json.toString())
            }
            edit.putInt("index", player.currentMediaItemIndex)
                .putLong("position", player.currentPosition.coerceAtLeast(0))
                .putBoolean("shuffle", player.shuffleModeEnabled)
                .putInt("repeat", player.repeatMode)
                .apply()
        }

        fun load(context: Context): SavedQueue? = try {
            val prefs = prefs(context)
            val json = JSONArray(prefs.getString("items", "[]"))
            val items = List(json.length()) {
                val o = json.getJSONObject(it)
                mediaItem(o.getString("uri"), o.getString("title"), o.getString("artist"), o.getString("path"))
            }
            val index = prefs.getInt("index", 0)
            if (index !in items.indices) null
            else SavedQueue(
                items, index, prefs.getLong("position", 0),
                prefs.getBoolean("shuffle", false), prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
            )
        } catch (_: Exception) {
            null
        }
    }
}
