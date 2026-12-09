package com.multipass.lockscreen.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.File

/** One book on the shelf. */
data class Book(
    val id: String,
    val title: String,
    val author: String,
    val bundled: Boolean,
)

/**
 * The reading room's shelf.
 *
 * Two short works ship with the app (written for MultiPass, stored in
 * assets/books). The user can add their own plain-text books with the
 * system file picker — no storage permission needed — and they are copied
 * into the app's private files directory. Reading position and text size
 * are saved per book, so a lockdown interrupted mid-chapter resumes there.
 */
class BookStore(private val context: Context) {

    private val prefs =
        context.getSharedPreferences("multipass_reading", Context.MODE_PRIVATE)

    fun bundled(): List<Book> = listOf(
        Book("field_notes", "Attention Is a Muscle", "MultiPass field notes", true),
        Book("small_hours", "Small Hours", "MultiPass field notes", true),
    )

    fun imported(): List<Book> =
        dir().listFiles { f -> f.isFile && f.extension.equals("txt", true) }
            ?.map {
                Book(
                    id = "file:" + it.name,
                    title = it.nameWithoutExtension.replace('_', ' ').trim(),
                    author = "Your library",
                    bundled = false,
                )
            }
            ?.sortedBy { it.title.lowercase() }
            ?: emptyList()

    fun all(): List<Book> = bundled() + imported()

    fun content(book: Book): String = try {
        if (book.bundled) {
            context.assets.open("books/${book.id}.txt").bufferedReader().use { it.readText() }
        } else {
            File(dir(), book.id.removePrefix("file:")).readText()
        }
    } catch (_: Exception) {
        ""
    }

    /** Copies a picked plain-text document into the private shelf. */
    fun import(uri: Uri): Boolean = try {
        val name = queryDisplayName(uri) ?: "book_${System.currentTimeMillis()}"
        val safe = name
            .replace(Regex("[^A-Za-z0-9 ._()-]"), "_")
            .trim()
            .ifBlank { "book" }
        val target = File(dir(), if (safe.endsWith(".txt", true)) safe else "$safe.txt")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
        } != null
    } catch (_: Exception) {
        false
    }

    fun remove(book: Book) {
        if (!book.bundled) {
            File(dir(), book.id.removePrefix("file:")).delete()
            prefs.edit().remove(progressKey(book.id)).apply()
        }
    }

    /** Saved position as scroll fraction, plus the reader text size. */
    fun progressOf(id: String): Pair<Float, Int> {
        val o = prefs.getString(progressKey(id), null)
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return 0f to 17
        return o.optDouble("fraction", 0.0).toFloat().coerceIn(0f, 1f) to
            o.optInt("size", 17).coerceIn(12, 30)
    }

    fun saveProgress(id: String, fraction: Float, sizeSp: Int) {
        val o = JSONObject()
            .put("fraction", fraction.toDouble())
            .put("size", sizeSp)
        prefs.edit().putString(progressKey(id), o.toString()).apply()
    }

    private fun progressKey(id: String) = "progress_$id"

    private fun queryDisplayName(uri: Uri): String? = try {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (_: Exception) {
        null
    }

    private fun dir(): File = File(context.filesDir, "books").apply { mkdirs() }
}
