package com.jester.app

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.Player
import com.jester.app.data.Repository
import com.jester.app.player.PlayerClient
import com.jester.app.ui.CoverPager
import com.jester.app.ui.DragDownLayout
import com.jester.app.ui.Palette
import com.jester.app.ui.WRAP
import com.jester.app.ui.dialogBuilder
import com.jester.app.ui.dp
import com.jester.app.ui.duration
import com.jester.app.ui.gradient
import com.jester.app.ui.horizontal
import com.jester.app.ui.iconButton
import com.jester.app.ui.lp
import com.jester.app.ui.margins
import com.jester.app.ui.ripple
import com.jester.app.ui.text
import com.jester.app.ui.vertical

/** Tela cheia da música que está tocando. */
class PlayerActivity : Activity() {

    private val repo by lazy { Repository.get(this) }
    private val client by lazy { PlayerClient(this) { render() } }
    private val ticker = Handler(Looper.getMainLooper())
    private var seeking = false

    private lateinit var heading: TextView
    private lateinit var pager: CoverPager
    private var order: List<Int> = emptyList()
    private val favoriteListener: () -> Unit = { pager.refreshFavorites() }
    private lateinit var seek: SeekBar
    private lateinit var elapsed: TextView
    private lateinit var total: TextView
    private lateinit var toggle: ImageView
    private lateinit var shuffle: ImageView
    private lateinit var repeat: ImageView

    private val tick = object : Runnable {
        override fun run() {
            updateProgress()
            ticker.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Palette.GREEN_DEEP
        window.navigationBarColor = Palette.NIGHT
        setContentView(DragDownLayout(this) { close(animate = false) }.apply { addView(this@PlayerActivity.layout()) })
    }

    /** Volta para a lista; aberto pela notificação, pode não haver nenhuma tela atrás. */
    @Suppress("DEPRECATION")
    private fun close(animate: Boolean = true) {
        if (isTaskRoot) startActivity(Intent(this, MainActivity::class.java))
        finish()
        if (!animate) overridePendingTransition(0, 0)
    }

    @Suppress("DEPRECATION")
    @Deprecated("API da Activity do sistema")
    override fun onBackPressed() = close()

    override fun onStart() {
        super.onStart()
        client.connect()
        repo.favoriteListeners += favoriteListener
        pager.refreshFavorites()
        ticker.post(tick)
    }

    override fun onStop() {
        ticker.removeCallbacks(tick)
        repo.favoriteListeners -= favoriteListener
        client.release()
        super.onStop()
    }

    private fun layout(): View = vertical().apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Palette.GREEN_DEEP, Palette.NIGHT)
        )
        setPadding(dp(12), dp(6), dp(12), dp(20))
        clipToPadding = false

        val bar = horizontal()
        bar.addView(iconButton(R.drawable.ic_back, "Voltar") { close() }, lp(dp(48), dp(48)))
        heading = text("Tocando agora", 15f, Palette.MUTED, bold = true).apply { gravity = Gravity.CENTER }
        bar.addView(heading, lp(0, WRAP, 1f))
        bar.addView(iconButton(R.drawable.ic_queue, "Fila") { showQueue() }, lp(dp(48), dp(48)))
        addView(bar)

        pager = CoverPager(
            context,
            isFavorite = { repo.isFavorite(it) },
            onFavorite = { repo.toggleFavorite(it) },
            onSwipe = { page -> order.getOrNull(page)?.let { client.player?.seekToDefaultPosition(it) } }
        )
        // De borda a borda, para a capa entrar pelo canto da tela.
        addView(pager, lp(height = 0, weight = 1f).margins(l = -dp(12), r = -dp(12)))

        seek = SeekBar(context).apply {
            max = 1000
            progressTintList = ColorStateList.valueOf(Palette.GOLD)
            thumbTintList = ColorStateList.valueOf(Palette.GOLD)
            progressBackgroundTintList = ColorStateList.valueOf(Palette.MINT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    if (fromUser) elapsed.text = duration(target(value))
                }

                override fun onStartTrackingTouch(bar: SeekBar) {
                    seeking = true
                }

                override fun onStopTrackingTouch(bar: SeekBar) {
                    seeking = false
                    client.player?.seekTo(target(bar.progress))
                }
            })
        }
        addView(seek, lp().margins(t = dp(14)))
        val times = horizontal().apply { setPadding(dp(16), 0, dp(16), 0) }
        elapsed = text("0:00", 12.5f, Palette.MUTED)
        total = text("0:00", 12.5f, Palette.MUTED)
        times.addView(elapsed)
        times.addView(View(context), lp(0, 1, 1f))
        times.addView(total)
        addView(times)

        val controls = horizontal().apply { gravity = Gravity.CENTER }
        shuffle = iconButton(R.drawable.ic_shuffle, "Aleatório") { client.player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
        repeat = iconButton(R.drawable.ic_repeat, "Repetir") {
            client.player?.let {
                it.repeatMode = when (it.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
            }
        }
        toggle = iconButton(R.drawable.ic_play, "Tocar", padding = 18) { client.toggle() }.apply {
            background = ripple(gradient(dp(40).toFloat(), Palette.PINK, Palette.PINK_LIGHT))
        }
        fun space() = controls.addView(View(context), lp(0, 1, 1f))
        controls.addView(shuffle, lp(dp(50), dp(50)))
        space()
        controls.addView(iconButton(R.drawable.ic_prev, "Anterior", padding = 10) { client.player?.seekToPrevious() }, lp(dp(60), dp(60)))
        space()
        controls.addView(toggle, lp(dp(76), dp(76)))
        space()
        controls.addView(iconButton(R.drawable.ic_next, "Próxima", padding = 10) { client.player?.seekToNextMediaItem() }, lp(dp(60), dp(60)))
        space()
        controls.addView(repeat, lp(dp(50), dp(50)))
        addView(controls, lp().margins(t = dp(12)))
    }

    private fun length(): Long = client.player?.duration?.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0

    private fun target(progress: Int) = length() * progress / 1000

    private fun updateProgress() {
        val p = client.player ?: return
        if (seeking) return
        val length = length()
        seek.progress = if (length > 0) (p.currentPosition * 1000 / length).toInt() else 0
        elapsed.text = duration(p.currentPosition)
        total.text = duration(length)
    }

    private fun render() {
        val p = client.player ?: return
        val item = p.currentMediaItem
        heading.text = if (item == null) "Nada tocando" else "Tocando agora"
        order = playOrder(p)
        pager.show(order.map { p.getMediaItemAt(it) }, order.indexOf(p.currentMediaItemIndex))
        toggle.setImageResource(if (p.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        toggle.contentDescription = if (p.isPlaying) "Pausar" else "Tocar"
        fun ImageView.active(on: Boolean) {
            imageTintList = ColorStateList.valueOf(if (on) Palette.GOLD else Palette.WHITE)
        }
        shuffle.active(p.shuffleModeEnabled)
        repeat.active(p.repeatMode != Player.REPEAT_MODE_OFF)
        repeat.setImageResource(if (p.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat)
        updateProgress()
    }

    /** Posições da fila na ordem em que vão tocar, já considerando o aleatório. */
    private fun playOrder(p: Player): List<Int> {
        val timeline = p.currentTimeline
        val order = ArrayList<Int>()
        var i = timeline.getFirstWindowIndex(p.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && order.size < p.mediaItemCount) {
            order += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
        }
        return order
    }

    private fun showQueue() {
        val p = client.player ?: return
        val order = playOrder(p)
        if (order.isEmpty()) return
        val names = order.map { p.getMediaItemAt(it).mediaMetadata.run { "$title\n$artist" } }
        val current = order.indexOf(p.currentMediaItemIndex)
        dialogBuilder()
            .setTitle("Fila")
            .setSingleChoiceItems(names.toTypedArray(), current) { dialog, at ->
                dialog.dismiss()
                client.player?.let {
                    if (order[at] < it.mediaItemCount) it.seekToDefaultPosition(order[at])
                    if (!it.isPlaying) client.toggle()
                }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }
}
