package com.jester.app.ui

import android.annotation.SuppressLint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.jester.app.R
import com.jester.app.data.Playlist
import com.jester.app.data.Song

/** Linha com capa, dois textos e um botão à direita; serve para músicas e playlists. */
class RowHolder(val row: LinearLayout, val cover: ImageView, val title: TextView, val subtitle: TextView, val action: ImageView) :
    RecyclerView.ViewHolder(row) {

    companion object {
        fun create(parent: ViewGroup): RowHolder {
            val c = parent.context
            val row = c.horizontal().apply {
                layoutParams = RecyclerView.LayoutParams(-1, WRAP)
                setPadding(c.dp(16), c.dp(7), c.dp(4), c.dp(7))
                background = ripple(rounded(Palette.NIGHT, 0f))
            }
            val cover = c.coverView(12f, 26f)
            row.addView(cover, lp(c.dp(52), c.dp(52)))
            val texts = c.vertical()
            val title = c.text("", 15.5f).apply {
                typeface = c.font(Weight.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val subtitle = c.text("", 13f, Palette.MUTED).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            texts.addView(title)
            texts.addView(subtitle, lp().margins(t = c.dp(1)))
            row.addView(texts, lp(0, WRAP, 1f).margins(l = c.dp(14)))
            val action = c.iconButton(R.drawable.ic_more, "Opções", tint = Palette.MUTED) {}
            row.addView(action, lp(c.dp(48), c.dp(48)))
            return RowHolder(row, cover, title, subtitle, action)
        }
    }
}

@SuppressLint("NotifyDataSetChanged")
class SongAdapter(
    private val onTap: (List<Song>, Int) -> Unit,
    private val onMenu: (Song) -> Unit
) : RecyclerView.Adapter<RowHolder>() {

    val songs = ArrayList<Song>()
    private var current: String? = null

    /** Quando existe, o botão da direita vira a alça de arrastar e o menu passa para o toque longo. */
    var dragHelper: ItemTouchHelper? = null

    fun submit(list: List<Song>) {
        if (list == songs) return
        songs.clear()
        songs += list
        notifyDataSetChanged()
    }

    fun setCurrent(mediaId: String?) {
        if (current == mediaId) return
        val old = current
        current = mediaId
        songs.forEachIndexed { i, s ->
            val id = s.uri.toString()
            if (id == old || id == mediaId) notifyItemChanged(i)
        }
    }

    override fun getItemCount() = songs.size

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
        val h = RowHolder.create(parent)
        fun at(action: (Int) -> Unit) = h.bindingAdapterPosition.let { if (it != RecyclerView.NO_POSITION) action(it) }
        h.row.setOnClickListener { at { onTap(songs.toList(), it) } }
        h.row.setOnLongClickListener {
            at { onMenu(songs[it]) }
            true
        }
        val helper = dragHelper
        if (helper == null) {
            h.action.setOnClickListener { at { onMenu(songs[it]) } }
        } else {
            h.action.setImageResource(R.drawable.ic_drag)
            h.action.contentDescription = "Arrastar para mudar a ordem"
            h.action.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) helper.startDrag(h)
                false
            }
        }
        return h
    }

    override fun onBindViewHolder(h: RowHolder, position: Int) {
        val song = songs[position]
        val playing = song.uri.toString() == current
        h.title.text = song.title
        h.title.setTextColor(if (playing) Palette.GOLD else Palette.WHITE)
        h.subtitle.text = "${song.artist} • ${duration(song.durationMs)}"
        Covers.load(h.cover, song.uri.toString(), h.row.context.dp(52))
    }
}

@SuppressLint("NotifyDataSetChanged")
class PlaylistAdapter(
    private val onTap: (Playlist) -> Unit,
    private val onMenu: (Playlist) -> Unit
) : RecyclerView.Adapter<RowHolder>() {

    private var items: List<Playlist> = emptyList()

    fun submit(list: List<Playlist>) {
        items = list
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = RowHolder.create(parent)

    override fun onBindViewHolder(h: RowHolder, position: Int) {
        val p = items[position]
        h.title.text = p.name
        h.subtitle.text = songCount(p.songCount)
        Covers.load(h.cover, null, 0)
        h.row.setOnClickListener { onTap(p) }
        h.row.setOnLongClickListener {
            onMenu(p)
            true
        }
        h.action.setOnClickListener { onMenu(p) }
    }
}

fun View.show(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.GONE
}
