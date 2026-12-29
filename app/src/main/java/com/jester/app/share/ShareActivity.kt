package com.jester.app.share

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.jester.app.MainActivity
import com.jester.app.R
import com.jester.app.ui.BtnStyle
import com.jester.app.ui.Palette
import com.jester.app.ui.Weight
import com.jester.app.ui.button
import com.jester.app.ui.dp
import com.jester.app.ui.font
import com.jester.app.ui.horizontal
import com.jester.app.ui.lp
import com.jester.app.ui.margins
import com.jester.app.ui.text
import com.jester.app.ui.vertical

/** Janelinha aberta pelo Compartilhar do YouTube. Começa a baixar na hora e pode ser fechada. */
class ShareActivity : Activity() {

    private var job: ShareJob? = null
    private var videoId: String? = null
    private lateinit var title: TextView
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private lateinit var actions: LinearLayout
    private var shownPhase: ShareJob.Phase? = null
    private val listener: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(layout())
        // Tocar fora sem querer não pode esconder o andamento.
        setFinishOnTouchOutside(false)
        begin(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        begin(intent)
    }

    private fun begin(intent: Intent) {
        job = null
        shownPhase = null
        videoId = YouTubeLink.videoId(intent.getStringExtra(Intent.EXTRA_TEXT))
        val id = videoId
        when {
            id == null -> message("Isto não é um vídeo do YouTube", "O Jester só recebe vídeos e músicas compartilhados pelo YouTube.")
            Build.VERSION.SDK_INT <= 28 &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED ->
                requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
            else -> start(id)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        val id = videoId ?: return
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) start(id)
        else message("Sem permissão", "O Jester precisa da permissão de arquivos para salvar a música no celular.")
    }

    private fun start(id: String) {
        job = DownloadService.start(this, id)
        render()
    }

    override fun onStart() {
        super.onStart()
        DownloadService.listeners += listener
        render()
    }

    override fun onStop() {
        DownloadService.listeners -= listener
        super.onStop()
    }

    private fun layout(): View = vertical(dp(24)).apply {
        val head = horizontal()
        head.addView(ImageView(context).apply { setImageResource(R.drawable.hat) }, lp(dp(52), dp(52)))
        title = text("Salvando música", 18f).apply {
            typeface = font(Weight.BLACK)
            maxLines = 3
        }
        head.addView(title, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).margins(l = dp(14)))
        addView(head)
        status = text("Preparando…", 14f, Palette.MUTED)
        addView(status, lp().margins(t = dp(14)))
        bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
            progressTintList = ColorStateList.valueOf(Palette.GOLD)
            indeterminateTintList = ColorStateList.valueOf(Palette.GOLD)
        }
        addView(bar, lp().margins(t = dp(8)))
        actions = horizontal().apply { gravity = Gravity.END }
        addView(actions, lp().margins(t = dp(14)))
    }

    private fun message(titleText: String, detail: String) {
        title.text = titleText
        status.text = detail
        bar.visibility = View.GONE
        buttons("Fechar" to { finish() })
    }

    private fun render() {
        val job = job ?: return
        title.text = job.name?.title ?: if (job.alreadySaved) "Música repetida" else "Salvando música"
        status.text = job.status()
        status.setTextColor(if (job.phase == ShareJob.Phase.FAILED) Palette.PINK_LIGHT else Palette.MUTED)
        bar.visibility = if (job.finished) View.GONE else View.VISIBLE
        bar.isIndeterminate = job.phase != ShareJob.Phase.DOWNLOADING
        bar.progress = job.percent
        // Recriar os botões a cada 1% engoliria toques.
        if (shownPhase == job.phase) return
        shownPhase = job.phase
        when (job.phase) {
            ShareJob.Phase.DONE -> buttons(
                "Fechar" to { finish() },
                "Tocar" to {
                    startActivity(MainActivity.playIntent(this, job.uri))
                    finish()
                }
            )
            ShareJob.Phase.FAILED -> buttons("Fechar" to { finish() }, "Tentar de novo" to {
                shownPhase = null
                start(job.videoId)
            })
            ShareJob.Phase.CANCELLED -> finish()
            else -> buttons("Cancelar" to { DownloadService.cancel(this, job) }, "Ocultar" to { finish() })
        }
    }

    /** O último botão é o principal. */
    private fun buttons(vararg items: Pair<String, () -> Unit>) {
        actions.removeAllViews()
        items.forEachIndexed { i, (label, action) ->
            val style = if (i == items.lastIndex) BtnStyle.PRIMARY else BtnStyle.GHOST
            actions.addView(
                button(label, style, action).apply { textSize = 14f },
                lp(ViewGroup.LayoutParams.WRAP_CONTENT).margins(l = dp(4))
            )
        }
    }
}
