package com.multipass.lockscreen.personal

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.multipass.lockscreen.data.AppPrefs

/**
 * Everything the user wants to see on their lock screen each morning:
 * name, greeting style, quote-of-the-day, focus word, clock display variants.
 */
class GreetingStore(context: Context) {

    private val prefs = AppPrefs(context)

    val name = mutableStateOf(prefs.ownerName)
    val quoteEnabled = mutableStateOf(prefs.quoteEnabled)
    val focusWord = mutableStateOf(prefs.focusWord)
    val clockStyle = mutableStateOf(prefs.clockStyle)          // classic | minimal | big
    val greetingStyle = mutableStateOf(prefs.greetingStyle)    // auto | morning | afternoon | evening | night

    fun update(
        newName: String = name.value,
        newQuote: Boolean = quoteEnabled.value,
        newFocus: String = focusWord.value,
        newClock: String = clockStyle.value,
        newGreeting: String = greetingStyle.value,
    ) {
        name.value = newName.trim()
        quoteEnabled.value = newQuote
        focusWord.value = newFocus.trim()
        clockStyle.value = newClock
        greetingStyle.value = newGreeting
        prefs.ownerName = name.value
        prefs.quoteEnabled = newQuote
        prefs.focusWord = focusWord.value
        prefs.clockStyle = newClock
        prefs.greetingStyle = newGreeting
    }

    /** Time-aware greeting matching the hour it is actually seen. */
    fun greetingFor(hour: Int): String {
        val who = if (name.value.isBlank()) "" else ", ${name.value}"
        return when (greetingStyle.value) {
            "morning" -> "Good morning$who"
            "afternoon" -> "Good afternoon$who"
            "evening" -> "Good evening$who"
            "night" -> "Sweet dreams$who"
            else -> when (hour) {
                in 5..11 -> "Good morning$who"
                in 12..16 -> "Good afternoon$who"
                in 17..20 -> "Good evening$who"
                else -> "Rise gently$who"
            }
        }
    }
}

/** A small hand-picked library so the lock screen can show a fresh thought each day. */
object DailyQuotes {
    private val quotes = listOf(
        "Discipline is choosing between what you want now and what you want most." to "Abraham Lincoln",
        "The best way to predict the future is to invent it." to "Alan Kay",
        "Do not go where the path may lead; go instead where there is no path and leave a trail." to "Ralph Waldo Emerson",
        "It always seems impossible until it's done." to "Nelson Mandela",
        "Well begun is half done." to "Aristotle",
        "Quality means doing it right when no one is looking." to "Henry Ford",
        "Simplicity is the ultimate sophistication." to "Leonardo da Vinci",
        "Action is the foundational key to all success." to "Pablo Picasso",
        "What we think, we become." to "Buddha",
        "Begin anywhere." to "John Cage",
        "Concentrate all your thoughts upon the work at hand." to "Alexander Graham Bell",
        "Little by little, one travels far." to "J.R.R. Tolkien",
    )

    /** Stable per-day selection — same quote all day, changes every morning. */
    fun ofToday(): Pair<String, String> {
        val day = System.currentTimeMillis() / 86_400_000L
        return quotes[(day % quotes.size).toInt()]
    }
}
