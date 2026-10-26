package com.multipass.lockscreen.stages

/** The kinds of security stages the user can chain. */
enum class StageType {
    PASSWORD,      // typed text password (any of the registered slots)
    VOICE,         // speak the enrolled secret word (offline MFCC match)
    QUESTION,      // answer one of the "only I know" secret questions
    PIN,           // numeric PIN
    BIOMETRIC;     // fingerprint / face via BiometricPrompt

    companion object {
        const val MIN_STAGES = 1  // allow removing stages; recommend 4+ in UI
        const val MAX_STAGES = 6
    }
}

/** One configured stage in the unlock sequence. */
data class StageConfig(
    val id: String,
    val type: StageType,
    val label: String,               // shown on the lock screen, e.g. "Say your word"
    /** For QUESTION: which question id. For others: unused. */
    val refId: String? = null
)

/**
 * Ordered chain of stages. The lock screen walks them one by one — every stage must be
 * passed before the phone unlocks. Stored as plain JSON in non-secret prefs (the list of
 * stage types is not sensitive; secrets live in the encrypted vaults).
 */
data class StagePlan(val stages: List<StageConfig>) {

    val size get() = stages.size

    fun isValid(): Boolean =
        stages.size in StageType.MIN_STAGES..StageType.MAX_STAGES &&
        stages.map { it.type }.distinct().size == stages.size &&
        stages.none { it.label.isBlank() }

    companion object {
        /** A sensible starter plan matching the user's vision exactly. */
        fun default(): StagePlan = StagePlan(
            listOf(
                StageConfig("s1", StageType.PASSWORD, "Enter a password"),
                StageConfig("s2", StageType.VOICE, "Speak your word"),
                StageConfig("s3", StageType.QUESTION, "Answer your question"),
                StageConfig("s4", StageType.BIOMETRIC, "Fingerprint or face"),
            )
        )
    }
}
