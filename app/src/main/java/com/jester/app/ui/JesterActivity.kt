package com.jester.app.ui

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.jester.app.PlayerActivity
import com.jester.app.R
import com.jester.app.data.Library
import com.jester.app.data.Repository
import com.jester.app.data.Song
import com.jester.app.player.PlayerClient

/**
 * Base das telas de lista: cabeçalho com losangos, conteúdo, lista e mini player no rodapé.
 * Também guarda o menu das músicas, igual em todas as telas.
 */
abstract class JesterActivity : Activity() {

    protected val repo by lazy { Repository.get(this) }
    protected val client by lazy { PlayerClient(this) { onPlayerChanged() } }

    /** Espaço entre o cabeçalho e a lista (busca, abas, card de atualização…). */
    protected lateinit var top: LinearLayout
    protected lateinit var list: RecyclerView
    protected lateinit var empty: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var subtitleView: TextView
    private lateinit var headerActions: LinearLayout

    private lateinit var mini: View
    private lateinit var miniCover: ImageView
    private lateinit var miniTitle: TextView
    private lateinit var miniArtist: TextView
    private lateinit var miniToggle: RingButton

    private var deleting: Song? = null
    private val libraryListener: () -> Unit = { render() }
    private val favoriteListener: () -> Unit = { render() }
    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            updateProgress()
            ticker.postDelayed(this, 500)
        }
    }

    /** Redesenha a lista a partir dos dados atuais. */
    protected abstract fun render()

    protected open fun onPlayerChanged() {
        val p = client.player
        val item = p?.currentMediaItem
        mini.show(item != null)
        (list.adapter as? SongAdapter)?.setCurrent(item?.mediaId)
        if (p == null || item == null) return
        miniTitle.text = item.mediaMetadata.title
        miniArtist.text = item.mediaMetadata.artist
        Covers.load(miniCover, item.mediaId, dp(56))
        miniToggle.setImageResource(if (p.playWhenReady && p.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        miniToggle.contentDescription = if (p.isPlaying) "Pausar" else "Tocar"
        updateProgress()
    }

    private fun updateProgress() {
        val p = client.player ?: return
        val total = p.duration
        miniToggle.progress = if (total > 0) p.currentPosition.toFloat() / total else 0f
    }

    protected fun setupScreen(title: String, showBack: Boolean) {
        window.statusBarColor = Palette.GREEN_DEEP
        window.navigationBarColor = Palette.SURFACE
        val root = vertical().apply { setBackgroundColor(Palette.NIGHT) }

        val header = horizontal().apply {
            background = HarlequinDrawable(Palette.GREEN, Palette.GREEN_DEEP, dpf(84f))
            setPadding(dp(if (showBack) 4 else 16), dp(12), dp(10), dp(12))
        }
        if (showBack) {
            header.addView(iconButton(R.drawable.ic_back, "Voltar") { finish() }, lp(dp(48), dp(48)))
        } else {
            header.addView(ImageView(this).apply { setImageResource(R.drawable.hat) }, lp(dp(54), dp(54)).margins(r = dp(12)))
        }
        val titles = vertical()
        titleView = text(title, 25f).apply {
            typeface = font(Weight.BLACK)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        subtitleView = text("", 13f, 0xE6FFFFFF.toInt()).apply { typeface = font(Weight.SEMIBOLD) }
        titles.addView(titleView)
        titles.addView(subtitleView)
        header.addView(titles, lp(0, WRAP, 1f))
        headerActions = horizontal()
        header.addView(headerActions)
        root.addView(header)

        top = vertical()
        root.addView(top)

        val area = FrameLayout(this)
        list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(context)
            clipToPadding = false
            setPadding(0, dp(4), 0, dp(16))
            itemAnimator = null
        }
        area.addView(list, FrameLayout.LayoutParams(-1, -1))
        empty = vertical(dp(32)).apply {
            gravity = Gravity.CENTER
            show(false)
        }
        area.addView(empty, FrameLayout.LayoutParams(-1, -1))
        root.addView(area, lp(height = 0, weight = 1f))

        mini = miniPlayer()
        root.addView(mini)
        setContentView(root)
    }

    protected fun setHeader(title: String, subtitle: String) {
        titleView.text = title
        subtitleView.text = subtitle
    }

    protected fun addHeaderIcon(icon: Int, description: String, onClick: () -> Unit) {
        headerActions.addView(iconButton(icon, description, onClick = onClick), lp(dp(48), dp(48)))
    }

    protected fun showEmpty(title: String?, message: String = "", button: Pair<String, () -> Unit>? = null) {
        empty.removeAllViews()
        empty.show(title != null)
        if (title == null) return
        empty.addView(ImageView(this).apply { setImageResource(R.drawable.hat) }, lp(dp(120), dp(120)))
        empty.addView(text(title, 19f, bold = true).apply { gravity = Gravity.CENTER }, lp().margins(t = dp(12)))
        empty.addView(text(message, 14.5f, Palette.MUTED).apply { gravity = Gravity.CENTER }, lp().margins(t = dp(6)))
        if (button != null) empty.addView(button(button.first, onClick = button.second), lp(WRAP).margins(t = dp(18)))
    }

    private fun miniPlayer(): View = vertical().apply {
        val r = dpf(24f)
        background = GradientDrawable().apply {
            setColor(Palette.SURFACE)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        val row = horizontal().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        miniCover = coverView(14f, 28f)
        row.addView(miniCover, lp(dp(56), dp(56)))
        val texts = vertical()
        miniTitle = text("", 16.5f).apply {
            typeface = font(Weight.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        miniArtist = text("", 13f, Palette.MUTED).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(miniTitle)
        texts.addView(miniArtist)
        row.addView(texts, lp(0, WRAP, 1f).margins(l = dp(16)))
        row.addView(iconButton(R.drawable.ic_next, "Próxima") { client.player?.seekToNextMediaItem() }, lp(dp(48), dp(48)))
        miniToggle = RingButton(context).apply {
            setImageResource(R.drawable.ic_play)
            contentDescription = "Tocar"
            imageTintList = ColorStateList.valueOf(Palette.GOLD)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = ripple(rounded(0, dpf(22f)))
            stateListAnimator = pressScale()
            setOnClickListener { client.toggle() }
        }
        row.addView(miniToggle, lp(dp(44), dp(44)).margins(l = dp(4)))
        addView(row)
        setOnClickListener { startActivity(Intent(context, PlayerActivity::class.java)) }
        show(false)
    }

    override fun onStart() {
        super.onStart()
        client.connect()
        Library.addListener(libraryListener)
        repo.favoriteListeners += favoriteListener
        Library.refresh(this)
        ticker.post(tick)
        render()
    }

    override fun onStop() {
        ticker.removeCallbacks(tick)
        Library.removeListener(libraryListener)
        repo.favoriteListeners -= favoriteListener
        client.release()
        super.onStop()
    }

    /** Toca e já abre a tela grande da música. */
    protected fun playAndOpen(songs: List<Song>, index: Int) =
        client.play(songs, index) { startActivity(Intent(this, PlayerActivity::class.java)) }

    /** Botões "Tocar" e "Aleatório" sobre a lista que está na tela. */
    protected fun playRow(songs: () -> List<Song>): LinearLayout = horizontal().apply {
        setPadding(dp(16), dp(10), dp(12), dp(4))
        fun small(label: String, icon: Int, style: BtnStyle, action: () -> Unit) = button(label, style, action).apply {
            setPadding(dp(14), dp(8), dp(16), dp(8))
            textSize = 14f
            val d = context.getDrawable(icon)!!.mutate().apply { setBounds(0, 0, dp(20), dp(20)) }
            setCompoundDrawablesRelative(d, null, null, null)
            compoundDrawableTintList = ColorStateList.valueOf(Palette.WHITE)
            compoundDrawablePadding = dp(6)
        }
        addView(small("Tocar", R.drawable.ic_play, BtnStyle.PRIMARY) { client.play(songs(), 0) }, lp(WRAP))
        addView(small("Aleatório", R.drawable.ic_shuffle, BtnStyle.SECONDARY) { client.shuffle(songs()) }, lp(WRAP).margins(l = dp(8)))
    }

    // Menu das músicas

    protected open fun songMenu(song: Song) {
        val favorite = repo.isFavorite(song.path)
        val options = listOf<Pair<String, () -> Unit>>(
            "Adicionar à fila" to {
                client.enqueue(song)
                toast("Adicionada à fila")
            },
            "Adicionar à playlist" to { choosePlaylist(song) },
            (if (favorite) "Remover das favoritas" else "Favoritar") to {
                repo.toggleFavorite(song.path)
            },
            "Excluir do celular" to { delete(song) }
        )
        dialogBuilder()
            .setTitle(song.title)
            .setItems(options.map { it.first }.toTypedArray()) { _, i -> options[i].second() }
            .show()
    }

    private fun choosePlaylist(song: Song) {
        val playlists = repo.playlists()
        fun add(id: Long, name: String) {
            toast(if (repo.addToPlaylist(id, song)) "Adicionada a $name" else "Já está em $name")
            render()
        }
        val names = listOf("+ Nova playlist") + playlists.map { it.name }
        dialogBuilder()
            .setTitle("Adicionar à playlist")
            .setItems(names.toTypedArray()) { _, i ->
                if (i == 0) promptName("Nova playlist", "Criar") { add(repo.createPlaylist(it), it) }
                else playlists[i - 1].let { add(it.id, it.name) }
            }
            .show()
    }

    /** Do Android 11 em diante a confirmação é a do próprio sistema. */
    private fun delete(song: Song) {
        if (Build.VERSION.SDK_INT >= 30) {
            deleting = song
            val request = MediaStore.createDeleteRequest(contentResolver, listOf(song.uri))
            startIntentSenderForResult(request.intentSender, REQUEST_DELETE, null, 0, 0, 0)
            return
        }
        confirm("Excluir música", "Excluir \"${song.title}\" do celular? Não dá para desfazer.", "Excluir") { deleteNow(song) }
    }

    private fun deleteNow(song: Song) {
        try {
            if (contentResolver.delete(song.uri, null, null) > 0) deleted(song) else toast("Não foi possível excluir")
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException) {
                deleting = song
                startIntentSenderForResult(e.userAction.actionIntent.intentSender, REQUEST_DELETE, null, 0, 0, 0)
            } else {
                toast("O Android não deixou excluir esta música")
            }
        }
    }

    @Deprecated("API da Activity do sistema")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_DELETE) return
        val song = deleting ?: return
        deleting = null
        if (resultCode != RESULT_OK) return
        // No Android 10 o sistema só libera o acesso; quem apaga ainda é o app.
        if (Build.VERSION.SDK_INT == 29) deleteNow(song) else deleted(song)
    }

    private fun deleted(song: Song) {
        client.forget(song)
        Library.refresh(this)
        toast("Música excluída")
    }

    protected fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val REQUEST_DELETE = 77
    }
}
