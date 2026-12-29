package com.jester.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import com.jester.app.R
import java.util.concurrent.Executors

/** Capas das músicas, lidas em segundo plano e guardadas em memória. */
object Covers {

    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Faixas sem capa, para não tentar de novo a cada rolagem. */
    private val missing = LruCache<String, Boolean>(2000)
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun load(view: ImageView, uri: String?, px: Int) {
        if (view.tag == uri && uri != null) return
        view.tag = uri
        val key = "$uri@$px"
        val ready = uri?.let { cache.get(key) }
        if (ready != null) {
            show(view, ready)
            return
        }
        placeholder(view)
        if (uri == null || missing.get(uri) == true) return
        val app = view.context.applicationContext
        pool.execute {
            if (view.tag != uri) return@execute
            val bitmap = try {
                read(app, Uri.parse(uri), px)
            } catch (_: Exception) {
                null
            }
            if (bitmap != null) cache.put(key, bitmap) else missing.put(uri, true)
            main.post { if (bitmap != null && view.tag == uri) show(view, bitmap) }
        }
    }

    private fun show(view: ImageView, bitmap: Bitmap) {
        view.setPadding(0, 0, 0, 0)
        view.scaleType = ImageView.ScaleType.CENTER_CROP
        view.setImageBitmap(bitmap)
    }

    private fun placeholder(view: ImageView) {
        view.scaleType = ImageView.ScaleType.CENTER_INSIDE
        view.setImageResource(R.drawable.hat)
    }

    private fun read(context: Context, uri: Uri, px: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) return context.contentResolver.loadThumbnail(uri, Size(px, px), null)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture ?: return null
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            options.inSampleSize = (minOf(options.outWidth, options.outHeight) / px).coerceAtLeast(1)
            options.inJustDecodeBounds = false
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } finally {
            retriever.release()
        }
    }
}

/** Quadro arredondado com losangos, usado para todas as capas. */
fun Context.coverView(radius: Float, tile: Float): ImageView = ImageView(this).apply {
    background = HarlequinDrawable(Palette.GREEN, Palette.GREEN_DEEP, dpf(tile))
    outlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: android.view.View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, dpf(radius))
        }
    }
    clipToOutline = true
}
