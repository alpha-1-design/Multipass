package com.multipass.lockscreen.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/**
 * Keystore-backed vault holding any number of password slots.
 * Each entry stores a random salt plus SHA-256(salt || password).
 * Verification uses a constant-time comparison over the hex digests.
 */
class PasswordVault(context: Context) {

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "multipass_vault",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    private val random = SecureRandom()

    fun list(): List<PasswordEntry> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            PasswordEntry(
                id = o.getString("id"),
                label = o.getString("label"),
                hashHex = o.getString("hash"),
                saltHex = o.getString("salt"),
                createdAt = o.getLong("created")
            )
        }
    }

    /** Adds a new password slot. Returns false if the plaintext is too short or duplicated. */
    fun add(label: String, plaintext: String): Boolean {
        if (plaintext.length < MIN_LENGTH) return false
        val entries = list().toMutableList()
        val salt = ByteArray(16).also(random::nextBytes)
        val hash = sha256(salt + plaintext.toByteArray(Charsets.UTF_8))
        // reject exact duplicates (same salt won't collide, so compare on re-hash with fixed salt)
        if (entries.any { verifyAgainst(it, plaintext) }) return false
        entries += PasswordEntry(
            id = UUID.randomUUID().toString(),
            label = label.ifBlank { "Password ${entries.size + 1}" },
            hashHex = hash.toHex(),
            saltHex = salt.toHex(),
            createdAt = System.currentTimeMillis()
        )
        persist(entries)
        return true
    }

    fun remove(id: String) {
        persist(list().filterNot { it.id == id })
    }

    /** True if [plaintext] matches ANY registered password. */
    fun verifyAny(plaintext: String): Boolean = list().any { verifyAgainst(it, plaintext) }

    /** Numeric PIN check — a PIN is just a digits-only password slot labeled "PIN". */
    fun verifyPin(pin: String): Boolean =
        pin.all { it.isDigit() } && list().any {
            it.label.equals("PIN", ignoreCase = true) && verifyAgainst(it, pin)
        }

    fun count(): Int = list().size

    private fun verifyAgainst(entry: PasswordEntry, plaintext: String): Boolean {
        val salt = entry.saltHex.hexToBytes()
        val candidate = sha256(salt + plaintext.toByteArray(Charsets.UTF_8)).toHex()
        return MessageDigest.isEqual(
            candidate.toByteArray(Charsets.US_ASCII),
            entry.hashHex.toByteArray(Charsets.US_ASCII)
        )
    }

    private fun persist(entries: List<PasswordEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("label", e.label)
                    .put("hash", e.hashHex)
                    .put("salt", e.saltHex)
                    .put("created", e.createdAt)
            )
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray =
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    companion object {
        private const val KEY = "passwords"
        const val MIN_LENGTH = 4
        /** Recommended minimum number of slots before enabling the lock screen. */
        const val RECOMMENDED_MIN_PASSWORDS = 4
    }
}
