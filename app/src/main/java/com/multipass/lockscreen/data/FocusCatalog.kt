package com.multipass.lockscreen.data

import android.content.pm.ApplicationInfo

/**
 * How much an app is built to hold attention.
 *
 * BRUTAL    endless short-form feeds. 5 minute default. No scrolling on auto-pilot.
 * HEAVY     long-form or feed apps. 15 minute default.
 * MESSAGING chat apps. May be needed for work, so the user gets asked.
 * ESSENTIAL phone, bank, maps, camera. Never limited, never counted.
 */
enum class Tier { BRUTAL, HEAVY, MESSAGING, ESSENTIAL, OTHER }

/** Apps found on the phone, with the tier we think they belong to. */
data class CatalogApp(val pkg: String, val label: String, val tier: Tier)

object FocusCatalog {

    /** Default daily allowance, in minutes. 0 means "no limit". */
    fun defaultLimit(tier: Tier): Int = when (tier) {
        Tier.BRUTAL -> 5
        Tier.HEAVY -> 15
        Tier.MESSAGING -> 20
        Tier.ESSENTIAL -> 0
        Tier.OTHER -> 0
    }

    /** Brutal apps may be rescued once a day, and only with the password. */
    fun allowsEmergency(tier: Tier): Boolean = tier != Tier.ESSENTIAL

    fun isHardByDefault(tier: Tier): Boolean = tier == Tier.BRUTAL || tier == Tier.HEAVY

    private val known: Map<String, Tier> = buildMap {
        // Endless feeds
        listOf(
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
            "com.ss.android.ugc.aweme", "com.instagram.android",
            "com.facebook.katana", "com.facebook.lite", "com.twitter.android",
            "com.snapchat.android", "com.reddit.frontpage", "com.pinterest",
            "com.tumblr", "com.bereal", "com.lemon8", "com.zhiliaoapp.musically.go",
            "com.linkedin.android", "com.google.android.apps.youtube.manga"
        ).forEach { put(it, Tier.BRUTAL) }

        // Long form and feeds
        listOf(
            "com.google.android.youtube", "com.netflix.mediaclient",
            "com.amazon.avod.thirdpartyclient", "tv.twitch.android.app",
            "com.primevideo", "com.disney.disneyplus", "com.google.android.apps.youtube.kids",
            "com.vanced.android.youtube", "com.spotify.music", "com.deezer.android.deezer",
            "com.quora.android", "com.medium.reader", "com.9gag.android"
        ).forEach { put(it, Tier.HEAVY) }

        // Chat apps (the work question comes later)
        listOf(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger",
            "org.telegram.messenger.web", "com.facebook.orca", "com.discord",
            "com.slack", "com.microsoft.teams", "com.viber.voip",
            "org.thoughtcrime.securesms", "com.google.android.apps.messaging",
            "com.instagram.barcelona", "com.azerion.messenger.android.data"
        ).forEach { put(it, Tier.MESSAGING) }

        // Must never be blocked
        listOf(
            "android", "com.android.systemui", "com.android.settings",
            "com.google.android.apps.maps", "com.google.android.apps.wallet",
            "com.android.vending", "com.google.android.gms",
            "com.google.android.dialer", "com.android.dialer",
            "com.android.phone", "com.google.android.contacts",
            "com.google.android.deskclock", "com.android.deskclock",
            "com.google.android.calculator", "com.android.calculator2",
            "com.google.android.calendar", "com.google.android.apps.photos",
            "com.google.android.gm", "com.google.android.apps.docs",
            "com.google.android.camera", "com.google.android.GoogleCamera",
            "com.android.camera", "com.google.android.apps.wellbeing",
            "com.android.settings.intelligence", "com.google.android.settings.intelligence",
            "com.google.android.googlequicksearchbox", "com.android.launcher3",
            "com.google.android.apps.nexuslauncher", "com.android.emergency",
            "com.google.android.apps.nbu.files", "com.google.android.apps.healthdata",
            "com.android.bluetooth", "com.google.android.feedback",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller"
        ).forEach { put(it, Tier.ESSENTIAL) }
    }

    /** Our guess for one package. Null when the package is not in the list. */
    fun knownTier(pkg: String): Tier? = known[pkg]

    /** Tier guess using the package name first, Android's category second. */
    fun classify(pkg: String, systemCategory: Int?): Tier {
        knownTier(pkg)?.let { return it }
        if (pkg.startsWith("com.android.") || pkg.startsWith("com.google.android.gms")) {
            // System apps are almost always needed by the phone itself.
            return Tier.ESSENTIAL
        }
        return when (systemCategory) {
            ApplicationInfo.CATEGORY_SOCIAL,
            ApplicationInfo.CATEGORY_VIDEO,
            ApplicationInfo.CATEGORY_GAME -> Tier.HEAVY
            ApplicationInfo.CATEGORY_PRODUCTIVITY,
            ApplicationInfo.CATEGORY_MAPS,
            ApplicationInfo.CATEGORY_AUDIO -> Tier.OTHER
            else -> Tier.OTHER
        }
    }

    /** The copy the block screen shows. Short, direct, no shame. */
    fun whyFor(tier: Tier): String = when (tier) {
        Tier.BRUTAL -> "This app is built to keep you scrolling. Every swipe is a small bet you will stay."
        Tier.HEAVY -> "Long sessions here eat the time you planned for something else."
        Tier.MESSAGING -> "You chose when this app is allowed, so it does not follow you all day."
        Tier.ESSENTIAL -> "You marked this app as needed. It is never limited."
        Tier.OTHER -> "You put a limit on this app yourself."
    }
}
