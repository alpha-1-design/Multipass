package com.multipass.lockscreen.security

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import android.util.Base64

data class SecretQuestion(val id: String, val question: String, val salt: String, val hash: String)

/**
 * "Only I would know" secret questions. Answers are normalized (lowercase, trimmed,
 * spaces collapsed) before salting + SHA-256 so capitalization/typos-of-spacing don't matter.
 */
class QuestionVault(context: Context) {

    private val prefs = EncryptedSharedPreferences.create(
        context, "question_vault",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun all(): List<SecretQuestion> {
        val json = prefs.getString(KEY, null) ?: return emptyList()
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            SecretQuestion(o.getString("id"), o.getString("q"), o.getString("s"), o.getString("h"))
        }
    }

    fun add(question: String, answer: String): Boolean {
        if (question.isBlank() || normalize(answer).isBlank()) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.let {
            Base64.encodeToString(it, Base64.NO_WRAP)
        }
        val entry = SecretQuestion(
            id = java.util.UUID.randomUUID().toString().take(8),
            question = question.trim(),
            salt = salt,
            hash = sha256(salt + normalize(answer))
        )
        val arr = JSONArray()
        all().forEach { arr.put(toJson(it)) }
        arr.put(toJson(entry))
        prefs.edit().putString(KEY, arr.toString()).apply()
        return true
    }

    fun remove(id: String) {
        val arr = JSONArray()
        all().filterNot { it.id == id }.forEach { arr.put(toJson(it)) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    /** Check an answer against a specific question; timing-safe compare. */
    fun verify(q: SecretQuestion, answer: String): Boolean {
        val candidate = sha256(q.salt + normalize(answer))
        return MessageDigest.isEqual(candidate.toByteArray(), q.hash.toByteArray())
    }

    private fun toJson(q: SecretQuestion) = JSONObject()
        .put("id", q.id).put("q", q.question).put("s", q.salt).put("h", q.hash)

    private fun normalize(a: String) = a.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun sha256(s: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object { private const val KEY = "questions" }
}
