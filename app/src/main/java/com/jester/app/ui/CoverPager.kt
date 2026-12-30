package com.jester.app.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.jester.app.R
import com.jester.app.player.path
import kotlin.math.abs

/** Capa grande com título e artista; deslizar para o lado troca de música ([onSwipe] recebe a página). */
@SuppressLint("ViewConstructor", "NotifyDataSetChanged")
class CoverPager(
    context: Context,
    private val isFavorite: (String) -> Boolean,
    private val onFavorite: (String) -> Unit,
    private val onSwipe: (Int) -> Unit
) : RecyclerView(context) {

    private val manager = LinearLayoutManager(context, HORIZONTAL, false)
    private val pages = Pages()
    private var items: List<MediaItem> = emptyList()
    private var ids: List<String> = emptyList()
    private var target = -1

    /** Só um gesto do usuário troca de música; rolagens feitas pelo app não. */
    private var dragged = false

    init {
        layoutManager = manager
        adapter = pages
        itemAnimator = null
        overScrollMode = OVER_SCROLL_NEVER
        PagerSnapHelper().attachToRecyclerView(this)
        addOnScrollListener(object : OnScrollListener() {
            override fun onScrollStateChanged(view: RecyclerView, state: Int) {
                if (state == SCROLL_STATE_DRAGGING) dragged = true
                if (state != SCROLL_STATE_IDLE || !dragged) return
                // Entre soltar o dedo e encaixar, nenhuma página está inteira na tela: espera a próxima parada.
                val page = manager.findFirstCompletelyVisibleItemPosition()
                if (page == NO_POSITION) return
                dragged = false
                if (page != target) {
                    target = page
                    onSwipe(page)
                }
            }
        })
    }

    /** Mostra a fila na ordem em que toca, com [current] na tela. */
    fun show(queue: List<MediaItem>, current: Int) {
        val fresh = queue.map { it.mediaId }
        val changed = fresh != ids
        items = queue
        if (changed) {
            ids = fresh
            dragged = false
            pages.notifyDataSetChanged()
        }
        if (current !in queue.indices || dragged || (!changed && current == target)) return
        val near = !changed && abs(current - target) == 1
        target = current
        if (near) smoothScrollToPosition(current) else scrollToPosition(current)
    }

    fun refreshFavorites() = pages.notifyItemRangeChanged(0, items.size)

    private class Page(root: View, val cover: ImageView, val title: TextView, val artist: TextView, val heart: ImageView) :
        RecyclerView.ViewHolder(root)

    private inner class Pages : RecyclerView.Adapter<Page>() {

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Page {
            val c = parent.context
            val root = c.vertical().apply {
                layoutParams = RecyclerView.LayoutParams(-1, -1)
                setPadding(c.dp(24), c.dp(8), c.dp(24), 0)
            }
            // A capa ocupa o que sobrar da página, sempre quadrada.
            val cover = c.coverView(26f, 110f)
            val area = object : FrameLayout(c) {
                override fun onMeasure(w: Int, h: Int) {
                    val side = minOf(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
                    cover.layoutParams = LayoutParams(side, side, Gravity.CENTER)
                    super.onMeasure(w, h)
                }
            }
            area.addView(cover)
            root.addView(area, LinearLayout.LayoutParams(-1, 0, 1f))

            val title = c.text("", 26f).apply {
                typeface = c.font(Weight.BLACK)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            root.addView(title, lp().margins(t = c.dp(18)))
            val row = c.horizontal()
            val artist = c.text("", 15.5f, Palette.MUTED).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            row.addView(artist, LinearLayout.LayoutParams(0, WRAP, 1f))
            val heart = c.iconButton(R.drawable.ic_heart_outline, "Favoritar") {}
            row.addView(heart, lp(c.dp(52), c.dp(52)))
            root.addView(row)

            val page = Page(root, cover, title, artist, heart)
            heart.setOnClickListener {
                items.getOrNull(page.bindingAdapterPosition)?.path?.takeIf { it.isNotEmpty() }?.let(onFavorite)
            }
            return page
        }

        override fun onBindViewHolder(page: Page, position: Int) {
            val item = items[position]
            page.title.text = item.mediaMetadata.title
            page.artist.text = item.mediaMetadata.artist
            Covers.load(page.cover, item.mediaId, 720)
            val loved = isFavorite(item.path)
            page.heart.setImageResource(if (loved) R.drawable.ic_heart else R.drawable.ic_heart_outline)
            page.heart.imageTintList = ColorStateList.valueOf(if (loved) Palette.PINK_LIGHT else Palette.WHITE)
            page.heart.contentDescription = if (loved) "Remover das favoritas" else "Favoritar"
        }
    }
}
