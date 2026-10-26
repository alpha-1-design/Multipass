package com.multipass.lockscreen.voice

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

data class VoiceProfile(
    val word: String,                 // the passphrase word, e.g. "aurora"
    val templates: List<FloatArray>,  // MFCC vectors from enrollment samples
    val threshold: Float = 0.86f      // cosine-similarity gate; lower = more lenient
)

/**
 * Stores voice templates for the spoken-word stage. Multiple enrollment samples
 * are kept; an unlock attempt passes if it matches ANY template above threshold.
 * Everything lives inside EncryptedSharedPreferences (Keystore-backed AES-256-GCM).
 */
class VoiceVault(context: Context) {

    private val prefs = EncryptedSharedPreferences.create(
        context, "voice_vault",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun save(word: String, samples: List<FloatArray>) {
        val arr = JSONArray()
        samples.forEach { vec ->
            val o = JSONObject()
            o.put("v", JSONArray(vec.toList()))
            arr.put(o)
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
        prefs.edit().putString(KEY_WORD, word.trim().lowercase()).apply()
    }

    fun load(): VoiceProfile? {
        val json = prefs.getString(KEY, null) ?: return null
        val word = prefs.getString(KEY_WORD, null) ?: return null
        val arr = JSONArray(json)
        val templates = ArrayList<FloatArray>(arr.length())
        for (i in 0 until arr.length()) {
            val list = arr.getJSONObject(i).getJSONArray("v")
            templates.add(FloatArray(list.length()) { j -> list.getDouble(j).toFloat() })
        }
        return VoiceProfile(word, templates)
    }

    fun clear() = prefs.edit().remove(KEY).remove(KEY_WORD).apply()

    /** Verify a fresh recording against stored templates. Returns best similarity. */
    fun verify(pcm: FloatArray): Pair<Float, Boolean> {
        val profile = load() ?: return 0f to false
        val candidate = Mfcc.features(pcm)
        var best = -1f
        for (t in profile.templates) {
            best = maxOf(best, Mfcc.cosineSimilarity(candidate, t))
        }
        return best to (best >= profile.threshold)
    }

    companion object {
        private const val KEY = "voice_templates"
        private const val KEY_WORD = "voice_word"
    }
}
