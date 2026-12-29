package com.jester.app.share

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.jester.app.MainActivity
import com.jester.app.R
import com.jester.app.data.Library
import com.jester.app.data.Repository
import com.yausername.youtubedl_android.YoutubeDL
import java.util.concurrent.Executors

/** Um vídeo compartilhado e o ponto em que ele está. */
class ShareJob(val videoId: String) {
    enum class Phase { WAITING, PREPARING, DOWNLOADING, SAVING, DONE, FAILED, CANCELLED }

    @Volatile var phase = Phase.WAITING
    @Volatile var percent = 0
    @Volatile var name: TrackName? = null
    @Volatile var uri: Uri? = null
    @Volatile var alreadySaved = false
    @Volatile var error: String? = null
    @Volatile var cancelled = false

    val finished get() = phase == Phase.DONE || phase == Phase.FAILED || phase == Phase.CANCELLED

    fun status(): String = when (phase) {
        Phase.WAITING -> "Na fila…"
        Phase.PREPARING -> "Preparando…"
        Phase.DOWNLOADING -> "Baixando… $percent%"
        Phase.SAVING -> "Salvando na biblioteca…"
        Phase.DONE -> if (alreadySaved) "Você já tem esta música" else "Pronto, já está na sua biblioteca"
        Phase.FAILED -> error ?: "Não foi possível salvar esta música."
        Phase.CANCELLED -> "Cancelado"
    }
}

/** Baixa em primeiro plano, um por vez, os vídeos que chegam pela [ShareActivity]. */
class DownloadService : Service() {

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Músicas compartilhadas", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val job = intent?.getStringExtra(EXTRA_VIDEO)?.let { jobs[it] }
        if (intent?.action == ACTION_CANCEL) {
            job?.let(::cancel)
            stopIfIdle()
            return START_NOT_STICKY
        }
        val notification = progressNotification(jobs.values.firstOrNull { !it.finished } ?: job)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION, notification)
        }
        worker.execute {
            if (job != null && !job.finished) process(job)
            main.post(::stopIfIdle)
        }
        return START_NOT_STICKY
    }

    /** Os vídeos entram em [jobs] na thread principal, então aqui não há corrida com um novo pedido. */
    private fun stopIfIdle() {
        if (jobs.values.any { !it.finished }) return
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun process(job: ShareJob) {
        val repo = Repository.get(this)
        try {
            val saved = repo.savedVideo(job.videoId)?.takeIf(::exists)
            if (saved != null) {
                job.alreadySaved = true
                job.uri = saved
                update(job, ShareJob.Phase.DONE)
                return
            }
            update(job, ShareJob.Phase.PREPARING)
            val (name, uri) = Downloader(applicationContext).run(job.videoId, object : Downloader.Progress {
                override val cancelled get() = job.cancelled

                override fun onDownload(percent: Int) {
                    if (job.phase == ShareJob.Phase.DOWNLOADING && percent == job.percent) return
                    job.percent = percent
                    update(job, ShareJob.Phase.DOWNLOADING)
                }

                override fun onSaving(name: TrackName) {
                    job.name = name
                    update(job, ShareJob.Phase.SAVING)
                }
            })
            repo.rememberVideo(job.videoId, uri)
            job.name = name
            job.uri = uri
            Library.refresh(this)
            update(job, ShareJob.Phase.DONE)
            notifyResult(job, name.title)
        } catch (_: YoutubeDL.CanceledException) {
            update(job, ShareJob.Phase.CANCELLED)
        } catch (e: ShareException) {
            job.error = e.message
            update(job, ShareJob.Phase.FAILED)
            notifyResult(job, "Música não salva")
        } catch (e: Exception) {
            android.util.Log.e("Jester", "Falha inesperada", e)
            update(job, ShareJob.Phase.FAILED)
            notifyResult(job, "Música não salva")
        }
    }

    private fun cancel(job: ShareJob) {
        job.cancelled = true
        if (job.phase == ShareJob.Phase.WAITING) {
            update(job, ShareJob.Phase.CANCELLED)
        } else {
            // Encerrar o processo pode demorar; não segura a thread principal.
            Thread { YoutubeDL.destroyProcessById(job.videoId) }.start()
        }
    }

    private fun exists(uri: Uri): Boolean = try {
        contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (_: Exception) {
        false
    }

    private fun update(job: ShareJob, phase: ShareJob.Phase) {
        job.phase = phase
        if (!job.finished) notifications.notify(NOTIFICATION, progressNotification(job))
        main.post { listeners.toList().forEach { it() } }
    }

    private fun progressNotification(job: ShareJob?): Notification {
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_jester)
            .setColor(0xFFD81467.toInt())
            .setContentTitle(job?.name?.title ?: "Salvando música")
            .setContentText(job?.status() ?: "Preparando…")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, job?.percent ?: 0, job?.phase != ShareJob.Phase.DOWNLOADING)
        if (job != null) {
            val cancel = PendingIntent.getService(
                this, job.videoId.hashCode(), intent(this, job.videoId).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(Notification.Action.Builder(null, "Cancelar", cancel).build())
        }
        return builder.build()
    }

    /** Aviso que fica depois do fim; tocar nele abre o Jester já tocando a música. */
    private fun notifyResult(job: ShareJob, title: String) {
        val open = PendingIntent.getActivity(
            this, job.videoId.hashCode(), MainActivity.playIntent(this, job.uri),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        notifications.notify(
            job.videoId, NOTIFICATION + 1,
            Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_jester)
                .setColor(0xFFD81467.toInt())
                .setContentTitle(title)
                .setContentText(job.status())
                .setStyle(Notification.BigTextStyle().bigText(job.status()))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }

    companion object {
        private const val CHANNEL = "share"
        private const val NOTIFICATION = 42
        private const val EXTRA_VIDEO = "video"
        private const val ACTION_CANCEL = "com.jester.app.CANCEL"

        private val jobs = java.util.concurrent.ConcurrentHashMap<String, ShareJob>()

        /** Avisados na thread principal a cada mudança. */
        val listeners = LinkedHashSet<() -> Unit>()

        private fun intent(context: Context, videoId: String) =
            Intent(context, DownloadService::class.java).putExtra(EXTRA_VIDEO, videoId)

        /** Compartilhar de novo algo que ainda está baixando só acompanha o que já existe. */
        fun start(context: Context, videoId: String): ShareJob {
            jobs[videoId]?.let { if (!it.finished) return it }
            val job = ShareJob(videoId)
            jobs[videoId] = job
            context.startForegroundService(intent(context, videoId))
            return job
        }

        fun cancel(context: Context, job: ShareJob) {
            if (!job.finished) context.startService(intent(context, job.videoId).setAction(ACTION_CANCEL))
        }
    }
}
