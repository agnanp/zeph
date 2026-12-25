package com.zeph.launcher.data

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * Bounded bitmap cache compliant with Android 17 (API 37) per-app memory limits.
 * Downscales app icons to exact minimal glyph size (e.g. 20dp in pixels) and converts
 * them to monochrome so memory overhead stays tiny (< 4 MB cap).
 */
class IconCache(maxMemoryBytes: Int = DEFAULT_MAX_BYTES) {

    private val cache = object : LruCache<String, Bitmap>(maxMemoryBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun getCached(key: String, sizePx: Int): Bitmap? = cache.get("$key@$sizePx")

    fun getOrLoad(key: String, sizePx: Int, loader: () -> Drawable?): Bitmap? {
        val cacheKey = "$key@$sizePx"
        cache.get(cacheKey)?.let { return it }
        val drawable = loader() ?: return null
        val bitmap = renderMonochromeGlyph(drawable, sizePx.coerceIn(16, 128))
        cache.put(cacheKey, bitmap)
        return bitmap
    }

    fun evictByPackage(packageName: String) {
        val prefix = "$packageName/"
        val snapshot = cache.snapshot()
        for (key in snapshot.keys) {
            if (key.startsWith(prefix)) {
                cache.remove(key)
            }
        }
    }

    fun trimMemory(level: Int): Boolean {
        return when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                cache.evictAll()
                true
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                cache.trimToSize(cache.maxSize() / 2)
                true
            }
            else -> false
        }
    }

    fun clear() {
        cache.evictAll()
    }

    private fun renderMonochromeGlyph(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val grayscaleMatrix = ColorMatrix().apply { setSaturation(0f) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(grayscaleMatrix)
        }
        val layerId = canvas.saveLayer(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), paint)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        canvas.restoreToCount(layerId)
        return bitmap
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 4 * 1024 * 1024 // 4 MB strict budget
    }
}
