package com.zeph.launcher.data

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * Bounded bitmap cache compliant with Android 17 (API 37) per-app memory limits.
 * Downscales app icons to exact minimal glyph size (e.g. 22dp in pixels) and renders
 * crisp monochrome artwork: uses Android's native AdaptiveIconDrawable.monochrome layer
 * when provided by the app, otherwise renders a clean desaturated grayscale bitmap.
 */
class IconCache(maxMemoryBytes: Int = DEFAULT_MAX_BYTES) {

    private val cache = object : LruCache<String, Bitmap>(maxMemoryBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun getCached(key: String, sizePx: Int, monochrome: Boolean = true): Bitmap? =
        cache.get(cacheKey(key, sizePx, monochrome))

    fun getOrLoad(key: String, sizePx: Int, monochrome: Boolean = true, loader: () -> Drawable?): Bitmap? {
        val fullKey = cacheKey(key, sizePx, monochrome)
        cache.get(fullKey)?.let { return it }
        val drawable = loader() ?: return null
        val clamped = sizePx.coerceIn(16, 128)
        val bitmap = if (monochrome) {
            renderMonochromeGlyph(drawable, clamped)
        } else {
            renderOriginalIcon(drawable, clamped)
        }
        cache.put(fullKey, bitmap)
        return bitmap
    }

    private fun cacheKey(key: String, sizePx: Int, monochrome: Boolean): String =
        "$key@$sizePx@${if (monochrome) "m" else "c"}"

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

    private fun renderOriginalIcon(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    private fun renderMonochromeGlyph(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Prefer Android 13+/17 native monochrome adaptive icon layer when available
        val monoLayer = (drawable as? AdaptiveIconDrawable)?.monochrome
        if (monoLayer != null) {
            val copy = monoLayer.constantState?.newDrawable()?.mutate() ?: monoLayer
            // Adaptive icon layers include an 18% inset on each side; scale gently to fill glyph bounds
            val inset = (-sizePx * 0.22f).toInt()
            copy.setBounds(inset, inset, sizePx - inset, sizePx - inset)
            copy.colorFilter = PorterDuffColorFilter(Color.rgb(225, 225, 230), PorterDuff.Mode.SRC_IN)
            copy.draw(canvas)
            return bitmap
        }

        // Fallback: true desaturated grayscale with subtle contrast lift so dark icons stay visible on #000000
        val grayscaleMatrix = ColorMatrix().apply { setSaturation(0f) }
        val contrastLift = ColorMatrix(
            floatArrayOf(
                1.12f, 0f, 0f, 0f, 12f,
                0f, 1.12f, 0f, 0f, 12f,
                0f, 0f, 1.12f, 0f, 12f,
                0f, 0f, 0f, 0.92f, 0f
            )
        )
        grayscaleMatrix.postConcat(contrastLift)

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
