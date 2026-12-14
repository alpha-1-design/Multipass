package com.multipass.lockscreen.ui.theme

/**
 * The block screen is a different mode from the rest of the app: darker,
 * quieter, and deliberately sparse. Colours are named by role rather than
 * scattered as hex literals so the surface ladder stays consistent.
 *
 * In dark UI, elevation is lightness: the closer a surface is to the viewer,
 * the lighter it is. Shadows do not carry depth here.
 */
object BlockPalette {
    const val BASE = "#0E0F12"
    const val SURFACE = "#121417"
    const val RAISED = "#1A1D22"
    const val CARD = "#22262C"
    const val KEYPAD = "#14141F"

    const val TEXT = "#E6E8EC"
    const val TEXT_SECONDARY = "#9AA1AD"
    const val TEXT_MUTED = "#7F8395"
    const val TEXT_FAINT = "#5A5E70"

    const val COUNTDOWN = "#FFC247"

    const val BRUTAL = "#FF5C7A"
    const val HEAVY = "#FFB020"
    const val MESSAGING = "#5BC8AF"
    const val ESSENTIAL = "#7ED0FF"
    const val OTHER = "#9B8CFF"
}
