package com.jester.app.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.jester.app.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Atualização pelo GitHub: o Actions publica `version.json` e `Jester.apk` na release `latest`.
 * Só baixa e instala quando o usuário pede ([download]); a instalação sempre passa pela confirmação do Android.
 */
object Updater {

    private const val BASE_URL = "https://github.com/MatheusTogni/Jester/releases/download/latest/"

    data class Release(val versionCode: Int, val versionName: String, val notes: String)

    enum class Phase { IDLE, DOWNLOADING, INSTALLING, FAILED }

    var available: Release? = null
        private set
    var phase: Phase = Phase.IDLE
        private set
    var progress: Int = 0
        private set
    var error: String? = null
        private set

    /** Chamado na thread principal sempre que algo muda (versão encontrada, progresso, erro). */
    var listener: (() -> Unit)? = null

    /** Tela de confirmação do instalador; a Activity aberta a mostra (senão é aberta numa task nova). */
    var onConfirm: ((Intent) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private const val CHECK_INTERVAL_MS = 60_000L

    @Volatile private var checking = false
    @Volatile private var lastCheck: Long? = null

    private fun notifyChanged() = main.post { listener?.invoke() }

    /**
     * Procura uma versão nova; chamado sempre que a tela inicial aparece, porque o processo pode
     * ficar vivo por dias. Consulta no máximo uma vez por minuto; se falhar, tenta na próxima abertura.
     */
    fun check() {
        val last = lastCheck
        if (checking || (last != null && SystemClock.elapsedRealtime() - last < CHECK_INTERVAL_MS)) return
        checking = true
        Thread {
            try {
                val json = JSONObject(httpGet(BASE_URL + "version.json").bufferedReader().use { it.readText() })
                val release = Release(
                    versionCode = json.getInt("versionCode"),
                    versionName = json.optString("versionName", json.getInt("versionCode").toString()),
                    notes = json.optString("notes", "").lineSequence().firstOrNull().orEmpty().trim()
                )
                if (release.versionCode > BuildConfig.VERSION_CODE) {
                    available = release
                    notifyChanged()
                }
                lastCheck = SystemClock.elapsedRealtime()
            } catch (e: Exception) {
                android.util.Log.w("Jester", "Não foi possível verificar atualizações", e)
            } finally {
                checking = false
            }
        }.start()
    }

    fun download(context: Context) {
        if (available == null || phase == Phase.DOWNLOADING) return
        val app = context.applicationContext
        phase = Phase.DOWNLOADING
        progress = 0
        error = null
        notifyChanged()
        Thread {
            try {
                val file = File(app.cacheDir, "update/Jester.apk")
                file.parentFile?.mkdirs()
                val conn = open(BASE_URL + "Jester.apk")
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read: Int
                        var done = 0L
                        while (input.read(buffer).also { read = it } >= 0) {
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) {
                                val percent = (done * 100 / total).toInt()
                                if (percent != progress) {
                                    progress = percent
                                    notifyChanged()
                                }
                            }
                        }
                    }
                }
                phase = Phase.INSTALLING
                notifyChanged()
                install(app, file)
            } catch (_: Exception) {
                fail("Não foi possível baixar a atualização. Verifique a internet e tente de novo.")
            }
        }.start()
    }

    private fun install(context: Context, file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("Jester.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val callback = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, InstallResultReceiver::class.java),
                flags
            )
            session.commit(callback.intentSender)
        }
    }

    internal fun confirm(context: Context, intent: Intent) {
        main.post {
            val show = onConfirm
            if (show != null) {
                show(intent)
            } else {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    internal fun fail(message: String) {
        phase = Phase.FAILED
        error = message
        notifyChanged()
    }

    private fun httpGet(url: String) = open(url).inputStream

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.useCaches = false
        conn.connectTimeout = 10_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("Cache-Control", "no-cache")
        if (conn.responseCode !in 200..299) {
            conn.disconnect()
            throw IllegalStateException("HTTP ${conn.responseCode}")
        }
        return conn
    }
}
