package com.multipass.lockscreen.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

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

    // ── Curated online gallery ────────────────────────────────────────────────

    data class WebWallpaper(val id: Int, val title: String, val author: String)

    /** Hand-picked collection IDs from Lorem Picsum, curated for portrait phone screens. */
    val curated: List<WebWallpaper> = listOf(
        WebWallpaper(1018, "Alpine Serenity", "Loic Peron"),
        WebWallpaper(1016, "Grand Canyon Light", "Bailey Zindel"),
        WebWallpaper(1039, "Falls in Mist", "Alexey Topolyanskiy"),
        WebWallpaper(1043, "Quiet Forest", "Luca Bravo"),
        WebWallpaper(110, "Dark Waters", "Alejandro Escamilla"),
        WebWallpaper(1036, "Coastal Calm", "Phil Decoder"),
        WebWallpaper(157, "Night City Rail", "Marcin Wichary"),
        WebWallpaper(1015, "River Gorge", "Bailey Zindel"),
        WebWallpaper(1057, "Golden Savanna", "Jordan Whitney"),
        WebWallpaper(1084, "Winter Stillness", "Christian Joudrey"),
        WebWallpaper(194, "Desert Lines", "Annie Spratt"),
        WebWallpaper(106, "Feathered Minimal", "Sebastian Boring"),
    )

    /** Download a curated wallpaper into the app store. Runs off the main thread. */
    suspend fun importFromWeb(wp: WebWallpaper): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL("https://picsum.photos/id/${wp.id}/720/1600")
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000; conn.readTimeout = 20_000
            conn.instanceFollowRedirects = true
            conn.inputStream.use { input ->
                val raw = BitmapFactory.decodeStream(input) ?: return@runCatching false
                val scaled = scaleAndCropToScreen(raw)
                activeFile.outputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                raw.recycle(); if (scaled !== raw) scaled.recycle()
                prefs.edit().putString(KEY_ORIGIN, "web:${wp.id}:${wp.title}").apply()
            }
            true
        }.getOrDefault(false)
    }

    fun originLabel(): String = prefs.getString(KEY_ORIGIN, null) ?: "none"

    companion object { private const val KEY_ORIGIN = "origin_uri" }
}
