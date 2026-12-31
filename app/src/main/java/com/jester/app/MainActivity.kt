package com.jester.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.jester.app.data.Library
import com.jester.app.data.Playlist
import com.jester.app.data.Song
import com.jester.app.ui.BtnStyle
import com.jester.app.ui.CARD_RADIUS
import com.jester.app.ui.JesterActivity
import com.jester.app.ui.Palette
import com.jester.app.ui.PlaylistAdapter
import com.jester.app.ui.SongAdapter
import com.jester.app.ui.WRAP
import com.jester.app.ui.button
import com.jester.app.ui.card
import com.jester.app.ui.confirm
import com.jester.app.ui.dialogBuilder
import com.jester.app.ui.dp
import com.jester.app.ui.dpf
import com.jester.app.ui.horizontal
import com.jester.app.ui.input
import com.jester.app.ui.lp
import com.jester.app.ui.margins
import com.jester.app.ui.promptName
import com.jester.app.ui.ripple
import com.jester.app.ui.rounded
import com.jester.app.ui.show
import com.jester.app.ui.text
import com.jester.app.ui.vertical
import com.jester.app.update.Updater
import java.text.Collator
import java.text.Normalizer

class MainActivity : JesterActivity() {

    private enum class Tab(val label: String) { SONGS("Músicas"), FAVORITES("Favoritas"), PLAYLISTS("Playlists") }

    private var tab = Tab.SONGS
    private val tabViews = HashMap<Tab, TextView>()
    private lateinit var search: EditText
    private lateinit var updateSlot: LinearLayout

    private val songAdapter = SongAdapter(onTap = { songs, i -> playAndOpen(songs, i) }, onMenu = { songMenu(it) })
    private val playlistAdapter = PlaylistAdapter(onTap = { open(it) }, onMenu = { playlistMenu(it) }, onNew = { newPlaylist() })
    private val prefs by lazy { getSharedPreferences("ui", Context.MODE_PRIVATE) }
    private val byName get() = prefs.getBoolean("sort_by_name", false)

    /** Versão recusada em "Agora não"; uma mais nova volta a mostrar o card. */
    private var dismissedVersion = 0
    private var installAfterPermission = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString("tab")?.let { tab = Tab.valueOf(it) }
        setupScreen("Jester", showBack = false)

        updateSlot = vertical().apply { setPadding(dp(16), 0, dp(16), 0) }
        top.addView(updateSlot)
        addHeaderIcon(R.drawable.ic_search, "Buscar") { toggleSearch() }
        addHeaderIcon(R.drawable.ic_sort, "Ordenar músicas") { chooseSort() }
        search = input("Buscar música ou artista")
        search.show(savedInstanceState?.getBoolean("searching") == true)
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = render()
        })
        top.addView(search, lp().margins(l = dp(16), t = dp(14), r = dp(16)))
        top.addView(tabs())

        if (savedInstanceState == null) {
            askPermissions()
            handlePlay(intent)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tab", tab.name)
        outState.putBoolean("searching", search.visibility == View.VISIBLE)
    }

    /** A lupa abre o campo já com o teclado; tocar de novo fecha e limpa a busca. */
    private fun toggleSearch() {
        val keyboard = getSystemService(InputMethodManager::class.java)
        if (search.visibility == View.VISIBLE) {
            keyboard.hideSoftInputFromWindow(search.windowToken, 0)
            search.setText("")
            search.show(false)
        } else {
            search.show(true)
            search.requestFocus()
            search.post { keyboard.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT) }
        }
    }

    @Suppress("DEPRECATION")
    @Deprecated("API da Activity do sistema")
    override fun onBackPressed() {
        if (search.visibility == View.VISIBLE) toggleSearch() else super.onBackPressed()
    }

    private fun chooseSort() {
        dialogBuilder()
            .setTitle("Ordenar músicas")
            .setSingleChoiceItems(arrayOf("Mais recentes", "Nome (A–Z)"), if (byName) 1 else 0) { dialog, i ->
                dialog.dismiss()
                prefs.edit().putBoolean("sort_by_name", i == 1).apply()
                render()
                list.scrollToPosition(0)
            }
            .show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handlePlay(intent)
    }

    override fun onStart() {
        super.onStart()
        Updater.listener = { refreshUpdateCard() }
        Updater.onConfirm = { startActivity(it) }
        refreshUpdateCard()
        Updater.check()
    }

    override fun onStop() {
        Updater.listener = null
        Updater.onConfirm = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (installAfterPermission && packageManager.canRequestPackageInstalls()) {
            installAfterPermission = false
            Updater.download(this)
        }
        playPending()
    }

    // Permissões

    private fun askPermissions() {
        val wanted = buildList {
            if (!Library.hasPermission(this@MainActivity)) add(Library.permission)
            if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) requestPermissions(wanted.toTypedArray(), REQUEST_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        Library.refresh(this)
        render()
    }

    private fun allowLibrary() {
        // Depois de duas recusas o Android não mostra mais o pedido; só os ajustes resolvem.
        if (shouldShowRequestPermissionRationale(Library.permission)) {
            askPermissions()
        } else {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    // Tocar a música que acabou de chegar pelo Compartilhar

    private var pendingPlay: String? = null

    private fun handlePlay(intent: Intent) {
        pendingPlay = intent.getStringExtra(EXTRA_PLAY)?.takeIf { it.startsWith("content://media/") }
        intent.removeExtra(EXTRA_PLAY)
        playPending()
    }

    /** A biblioteca pode ainda não ter visto a música nova; tenta de novo quando ela recarregar. */
    private fun playPending() {
        val uri = pendingPlay ?: return
        // O MediaStore pode devolver a mesma música por outro volume; o id no final é o que conta.
        val song = Library.songs.find { it.uri.lastPathSegment == Uri.parse(uri).lastPathSegment } ?: return
        pendingPlay = null
        playAndOpen(listOf(song), 0)
    }

    // Lista

    private fun tabs(): View = horizontal().apply {
        setPadding(dp(16), dp(12), dp(16), dp(6))
        Tab.entries.forEach { t ->
            val view = text(t.label, 15f, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(18), dp(8), dp(18), dp(8))
                setOnClickListener {
                    tab = t
                    render()
                    list.scrollToPosition(0)
                }
            }
            tabViews[t] = view
            addView(view, lp(WRAP).margins(r = dp(8)))
        }
    }

    override fun render() {
        tabViews.forEach { (t, view) ->
            val on = t == tab
            view.background = ripple(rounded(if (on) Palette.GOLD else Palette.SURFACE, dpf(20f)))
            view.setTextColor(if (on) Palette.INK else Palette.MUTED)
        }
        setHeader("Jester")
        val query = fold(search.text.toString().trim())
        if (tab == Tab.PLAYLISTS) renderPlaylists(query) else renderSongs(query)
        playPending()
    }

    private fun renderPlaylists(query: String) {
        if (list.adapter !== playlistAdapter) list.adapter = playlistAdapter
        val items = repo.playlists().filter { query in fold(it.name) }
        playlistAdapter.submit(items)
        when {
            items.isNotEmpty() -> showEmpty(null)
            query.isNotEmpty() -> showEmpty("Nada encontrado", "Nenhuma playlist com esse nome.")
            else -> showEmpty("Nenhuma playlist", "Crie uma e monte a sua sequência.", "Nova playlist" to { newPlaylist() })
        }
    }

    private fun renderSongs(query: String) {
        if (list.adapter !== songAdapter) list.adapter = songAdapter
        val favorites = tab == Tab.FAVORITES
        val source = if (favorites) repo.favorites() else sorted(Library.songs)
        val songs = if (query.isEmpty()) source else source.filter { query in fold("${it.title} ${it.artist} ${it.album}") }
        songAdapter.submit(songs)
        songAdapter.setCurrent(client.player?.currentMediaItem?.mediaId)
        when {
            songs.isNotEmpty() -> showEmpty(null)
            !Library.hasPermission(this) -> showEmpty(
                "Cadê a música?", "O Jester precisa da sua permissão para ler as músicas do celular.",
                "Permitir acesso" to { allowLibrary() }
            )
            !Library.loaded -> showEmpty(null)
            query.isNotEmpty() -> showEmpty("Nada encontrado", "Tente outro nome de música ou artista.")
            favorites -> showEmpty("Nenhuma favorita", "Toque no coração na tela do player para guardar aqui.")
            else -> showEmpty("Silêncio na corte", "Não há músicas neste celular ainda.")
        }
    }

    private fun sorted(songs: List<Song>): List<Song> {
        if (!byName) return songs.sortedByDescending { it.addedAt }
        val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
        return songs.map { collator.getCollationKey(it.title) to it }.sortedBy { it.first }.map { it.second }
    }

    /** Busca sem diferenciar acentos nem maiúsculas. */
    private fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()

    private fun open(playlist: Playlist) =
        startActivity(Intent(this, PlaylistActivity::class.java).putExtra(PlaylistActivity.EXTRA_ID, playlist.id))

    private fun newPlaylist() = promptName("Nova playlist", "Criar") {
        repo.createPlaylist(it)
        render()
    }

    private fun playlistMenu(p: Playlist) {
        dialogBuilder()
            .setTitle(p.name)
            .setItems(arrayOf("Tocar", "Renomear", "Excluir playlist")) { _, i ->
                when (i) {
                    0 -> client.play(repo.songsOf(p.id), 0)
                    1 -> promptName("Renomear playlist", "Salvar", p.name) {
                        repo.renamePlaylist(p.id, it)
                        render()
                    }
                    else -> confirm("Excluir playlist", "Excluir \"${p.name}\"? As músicas continuam no celular.", "Excluir") {
                        repo.deletePlaylist(p.id)
                        render()
                    }
                }
            }
            .show()
    }

    // Atualização pelo GitHub

    /** Card no topo quando há versão nova. Nada é baixado até o usuário tocar em "Atualizar". */
    private fun updateCard(): View? {
        val release = Updater.available ?: return null
        if (release.versionCode <= dismissedVersion) return null

        val box = card()
        box.background = rounded(Palette.SURFACE, dpf(CARD_RADIUS), Palette.GOLD, dp(2))

        val head = horizontal()
        head.addView(ImageView(this).apply { setImageResource(R.drawable.hat) }, lp(dp(48), dp(48)))
        val texts = vertical()
        texts.addView(text("Nova versão disponível", 17f, bold = true))
        texts.addView(text("Atualizar para a versão ${release.versionName}?", 14f, Palette.MUTED))
        head.addView(texts, lp(0, WRAP, 1f).margins(l = dp(12)))
        box.addView(head)

        if (release.notes.isNotEmpty()) {
            box.addView(text(release.notes, 13f, Palette.MUTED).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, lp().margins(t = dp(10)))
        }

        val error = Updater.error
        if (Updater.phase == Updater.Phase.FAILED && error != null) {
            box.addView(text(error, 13f, Palette.PINK_LIGHT, bold = true), lp().margins(t = dp(10)))
        }

        val actions = horizontal()
        actions.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        when (Updater.phase) {
            Updater.Phase.DOWNLOADING ->
                actions.addView(text("Baixando… ${Updater.progress}%", 14f, Palette.GOLD, bold = true), lp(WRAP).margins(r = dp(6)))
            Updater.Phase.INSTALLING -> {
                actions.addView(text("Aguardando o instalador…", 14f, Palette.GOLD, bold = true), lp(0, WRAP, 1f))
                actions.addView(button("Tentar de novo", BtnStyle.GHOST) { startUpdate() }, lp(WRAP))
            }
            else -> {
                actions.addView(button("Agora não", BtnStyle.GHOST) {
                    dismissedVersion = release.versionCode
                    refreshUpdateCard()
                }, lp(WRAP))
                val label = if (Updater.phase == Updater.Phase.FAILED) "Tentar de novo" else "Atualizar"
                actions.addView(button(label) { startUpdate() }, lp(WRAP).margins(l = dp(8)))
            }
        }
        box.addView(actions, lp().margins(t = dp(12)))
        return box
    }

    private fun refreshUpdateCard() {
        updateSlot.removeAllViews()
        updateCard()?.let { updateSlot.addView(it, lp().margins(t = dp(14))) }
    }

    private fun startUpdate() {
        if (!packageManager.canRequestPackageInstalls()) {
            confirm(
                "Permitir atualizações",
                "Para instalar a versão nova, o Android precisa que o Jester tenha permissão para instalar apps. " +
                    "Na próxima tela, ative \"Permitir desta fonte\" e volte para o Jester.",
                "Abrir ajustes"
            ) {
                installAfterPermission = true
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
            return
        }
        Updater.download(this)
    }

    companion object {
        private const val EXTRA_PLAY = "play"
        private const val REQUEST_PERMISSIONS = 1
        private val ACCENTS = Regex("\\p{Mn}+")

        /** Abre o Jester; com [uri], já tocando essa música. */
        fun playIntent(context: Context, uri: Uri?): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_PLAY, uri?.toString())
    }
}
