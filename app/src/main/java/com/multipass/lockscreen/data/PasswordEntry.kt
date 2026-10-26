package com.multipass.lockscreen.data

/**
 * One registered lock-screen password.
 * The plaintext is never stored — only a salted SHA-256 digest.
 */
data class PasswordEntry(
    val id: String,          // random UUID
    val label: String,       // e.g. "Personal", "Work", "Backup 1"…
    val hashHex: String,     // hex(SHA-256(salt || password))
    val saltHex: String,     // hex(random 16 bytes)
    val createdAt: Long      // epoch millis
)
