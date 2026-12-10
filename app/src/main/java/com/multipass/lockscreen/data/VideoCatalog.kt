package com.multipass.lockscreen.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** One focus video on the shelf. */
data class FocusVideo(
    val id: String,
    val title: String,
    val channel: String,
    val note: String,
    val userAdded: Boolean = false,
)

/**
 * The focus-video shelf.
 *
 * Only this list and the user's own additions play — nothing else. The
 * player uses YouTube's official privacy-enhanced iframe embed
 * (youtube-nocookie.com), which streams through YouTube's own player: no
 * downloads, no ripping, no third-party calls. That keeps the app compliant
 * with YouTube's Terms of Service — we embed, we never copy video streams.
 *
 * The curated entries are stable, well-known talks and study streams. The
 * user can paste a YouTube link to add their own; the parser accepts
 * watch?v=, youtu.be/, /shorts/, /embed/ and bare 11-character IDs.
 */
object VideoCatalog {

    val curated: List<FocusVideo> = listOf(
        FocusVideo(
            "Hu4Yvq-g7_Y",
            "How to Get Your Brain to Focus",
            "Chris Bailey · TEDxManchester",
            "A practical talk on training attention back.",
        ),
        FocusVideo(
            "3E7hkPZ-HTk",
            "Quit Social Media",
            "Dr. Cal Newport · TEDxTysons",
            "Why attention is the real currency of the new economy.",
        ),
        FocusVideo(
            "gHREDrcGr4k",
            "Living Without Social Media Won't Cost You Your Career",
            "Cal Newport",
            "The career case for logging off.",
        ),
        FocusVideo(
            "CKDYt1sgymg",
            "Your Brain Is Being Hijacked",
            "Cal Newport · Deep Questions",
            "How feeds rewire attention, and the way out.",
        ),
        FocusVideo(
            "jfKfPfyJRdk",
            "lofi hip hop radio — beats to relax/study to",
            "Lofi Girl · 24/7 live",
            "Background beats for deep work.",
        ),
        FocusVideo(
            "mUN_Qjd0E18",
            "Lofi Hip Hop Radio — Beats to Relax/Study to",
            "Chill station",
            "Another calm stream for study sessions.",
        ),
    )

    fun user(context: Context): List<FocusVideo> = try {
        val arr = JSONArray(prefs(context).getString(KEY, "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            FocusVideo(
                id = o.getString("id"),
                title = o.optString("title", "Your video"),
                channel = o.optString("channel", "Your library"),
                note = o.optString("note", ""),
                userAdded = true,
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun all(context: Context): List<FocusVideo> = curated + user(context)

    fun add(context: Context, video: FocusVideo) {
        if (user(context).any { it.id == video.id }) return
        val arr = JSONArray()
        user(context).forEach {
            arr.put(videoJson(it))
        }
        arr.put(videoJson(video))
        prefs(context).edit().putString(KEY, arr.toString()).apply()
    }

    fun remove(context: Context, id: String) {
        val arr = JSONArray()
        user(context).filterNot { it.id == id }.forEach { arr.put(videoJson(it)) }
        prefs(context).edit().putString(KEY, arr.toString()).apply()
    }

    private fun videoJson(v: FocusVideo): JSONObject =
        JSONObject()
            .put("id", v.id)
            .put("title", v.title)
            .put("channel", v.channel)
            .put("note", v.note)

    /** Extracts the video ID from a pasted link or a bare ID, else null. */
    fun parseVideoId(input: String): String? {
        val s = input.trim()
        if (Regex("^[A-Za-z0-9_-]{11}$").matches(s)) return s
        val patterns = listOf(
            Regex("[?&]v=([A-Za-z0-9_-]{11})"),
            Regex("youtu\\.be/([A-Za-z0-9_-]{11})"),
            Regex("embed/([A-Za-z0-9_-]{11})"),
            Regex("shorts/([A-Za-z0-9_-]{11})"),
        )
        for (p in patterns) {
            val m = p.find(s) ?: continue
            return m.groupValues[1]
        }
        return null
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("multipass_videos", Context.MODE_PRIVATE)

    private const val KEY = "user_videos"
}
