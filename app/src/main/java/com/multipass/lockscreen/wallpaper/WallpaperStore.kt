package com.multipass.lockscreen.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File

/**
 * Lock-screen wallpaper manager: pick any image (gallery, Files, camera photo) and the app
 * crops/scales it to device resolution and stores it privately. Also exposes the current
 * system wallpaper path so users can just say "use what I already have".
 */
class WallpaperStore(context: Context) {

    private val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
    private val activeFile = File(dir, "active.jpg")
    private val prefs = context.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE)

    val hasCustom: Boolean get() = activeFile.exists()
    val activeUri: Uri? get() = if (hasCustom) Uri.fromFile(activeFile) else null

    /** Import from any content:// uri (Photo Picker result). Returns false on failure. */
    fun import(context: Context, source: Uri): Boolean = runCatching {
        val input = context.contentResolver.openInputStream(source) ?: return false
        val raw = input.use { BitmapFactory.decodeStream(it) } ?: return false
        val scaled = scaleAndCropToScreen(raw)
        activeFile.outputStream().use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 88, out) }
        raw.recycle(); if (scaled !== raw) scaled.recycle()
        prefs.edit().putString(KEY_ORIGIN, source.toString()).apply()
        true
    }.getOrDefault(false)

    fun clear() {
        activeFile.delete()
        prefs.edit().remove(KEY_ORIGIN).apply()
    }

    fun loadBitmap(): Bitmap? = runCatching {
        if (!hasCustom) return null
        val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
        BitmapFactory.decodeFile(activeFile.absolutePath, opts)
    }.getOrNull()

    /** Center-crop to the screen aspect ratio, downscale for RAM-friendliness (Spark 30C). */
    private fun scaleAndCropToScreen(src: Bitmap): Bitmap {
        val metrics = android.content.res.Resources.getSystem().displayMetrics
        val targetW = 720                                  // lock surface doesn't need more
        val targetH = (targetW * metrics.heightPixels / metrics.widthPixels)
        val srcAspect = src.width.toFloat() / src.height
        val dstAspect = targetW.toFloat() / targetH
        val cropW: Int; val cropH: Int
        if (srcAspect > dstAspect) {
            cropH = src.height; cropW = (cropH * dstAspect).toInt()
        } else {
            cropW = src.width; cropH = (cropW / dstAspect).toInt()
        }
        val x = (src.width - cropW) / 2; val y = (src.height - cropH) / 2
        val cropped = Bitmap.createBitmap(src, x, y, cropW, cropH)
        return Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
    }

    companion object { private const val KEY_ORIGIN = "origin_uri" }
}
