package com.jester.app

import android.os.Bundle
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.jester.app.data.Library
import com.jester.app.ui.JesterActivity
import com.jester.app.ui.SongAdapter
import com.jester.app.ui.confirm
import com.jester.app.ui.dialogBuilder
import com.jester.app.ui.promptName
import com.jester.app.ui.show
import com.jester.app.ui.songCount

/** Músicas de uma playlist: a alça arrasta para mudar a ordem e deslizar tira da playlist. */
class PlaylistActivity : JesterActivity() {

    private val playlistId by lazy { intent.getLongExtra(EXTRA_ID, -1) }
    private val adapter = SongAdapter(onTap = { songs, i -> client.play(songs, i) }, onMenu = { songMenu(it) })
    private var dragging = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupScreen("", showBack = true)
        addHeaderIcon(R.drawable.ic_more, "Opções da playlist") { playlistMenu() }
        top.addView(playRow({ adapter.songs.toList() }))
        val helper = ItemTouchHelper(Gestures())
        adapter.dragHelper = helper
        list.adapter = adapter
        helper.attachToRecyclerView(list)
    }

    override fun render() {
        if (dragging) return
        val playlist = repo.playlist(playlistId) ?: return finish()
        val songs = repo.songsOf(playlistId)
        setHeader(playlist.name, songCount(songs.size))
        adapter.submit(songs)
        top.show(songs.isNotEmpty())
        if (songs.isNotEmpty() || !Library.loaded) showEmpty(null)
        else showEmpty("Playlist vazia", "Na lista de músicas, toque nos três pontinhos e escolha \"Adicionar à playlist\".")
    }

    private fun playlistMenu() {
        val name = repo.playlist(playlistId)?.name ?: return
        dialogBuilder()
            .setTitle(name)
            .setItems(arrayOf("Renomear", "Excluir playlist")) { _, i ->
                if (i == 0) {
                    promptName("Renomear playlist", "Salvar", name) {
                        repo.renamePlaylist(playlistId, it)
                        render()
                    }
                } else {
                    confirm("Excluir playlist", "Excluir \"$name\"? As músicas continuam no celular.", "Excluir") {
                        repo.deletePlaylist(playlistId)
                        finish()
                    }
                }
            }
            .show()
    }

    private inner class Gestures : ItemTouchHelper.SimpleCallback(
        ItemTouchHelper.UP or ItemTouchHelper.DOWN,
        ItemTouchHelper.START or ItemTouchHelper.END
    ) {
        override fun isLongPressDragEnabled() = false

        override fun onSelectedChanged(holder: RecyclerView.ViewHolder?, state: Int) {
            super.onSelectedChanged(holder, state)
            if (state != ItemTouchHelper.ACTION_STATE_IDLE) dragging = true
        }

        override fun onMove(view: RecyclerView, holder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            val from = holder.bindingAdapterPosition
            val to = target.bindingAdapterPosition
            if (from < 0 || to < 0) return false
            adapter.songs.add(to, adapter.songs.removeAt(from))
            adapter.notifyItemMoved(from, to)
            return true
        }

        override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) {
            val at = holder.bindingAdapterPosition
            if (at < 0) return
            val song = adapter.songs.removeAt(at)
            adapter.notifyItemRemoved(at)
            repo.removeFromPlaylist(playlistId, song)
            dragging = false
            toast("Removida da playlist")
            render()
        }

        override fun clearView(view: RecyclerView, holder: RecyclerView.ViewHolder) {
            super.clearView(view, holder)
            if (!dragging) return
            dragging = false
            repo.reorder(playlistId, adapter.songs)
            view.post { render() }
        }
    }

    companion object {
        const val EXTRA_ID = "playlist_id"
    }
}
