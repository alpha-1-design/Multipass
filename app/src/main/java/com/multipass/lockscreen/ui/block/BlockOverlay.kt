package com.multipass.lockscreen.ui.block

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.multipass.lockscreen.data.AppRule
import com.multipass.lockscreen.data.Tier
import com.multipass.lockscreen.policy.BlockKind
import com.multipass.lockscreen.policy.Decision
import com.multipass.lockscreen.policy.PassState
import com.multipass.lockscreen.policy.PolicyEngine
import com.multipass.lockscreen.ui.reader.ReaderActivity
import com.multipass.lockscreen.ui.theme.BlockPalette
import com.multipass.lockscreen.ui.video.FocusVideosActivity
import com.multipass.lockscreen.util.AttemptThrottle

/**
 * Full-screen block screen drawn as a system overlay above the limited app.
 *
 * Why an overlay and not an activity: Android blocks background activity
 * starts, but an app with "Appear on top" may draw a window at any time.
 * The overlay takes every tap, so the app under it cannot be used.
 *
 * The way out is the user's own escape PIN, entered on our keypad, so no
 * keyboard has to open inside the overlay. During a lockdown there is no
 * keypad and no emergency pass — only the reading room and the focus
 * videos, which are part of MultiPass itself.
 */
class BlockOverlay(
    private val context: Context,
    private val checkPin: (String) -> Boolean,
    private val onPassGranted: (String) -> Unit,
    private val onEmergency: (String) -> Unit,
    private val onClose: () -> Unit,
) {

    data class Info(
        val pkg: String,
        val label: String,
        val icon: Drawable?,
        val rule: AppRule,
        val decision: Decision,
        val pass: PassState,
    )

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    // Persistent: wrong-PIN waits survive overlay recreation and reboots.
    private val throttle = AttemptThrottle(context)

    private var root: FrameLayout? = null
    private var content: LinearLayout? = null
    private var countdown: TextView? = null
    private var current: Info? = null
    private var lastKeypad: LinearLayout? = null

    var showing = false
        private set

    val currentPkg: String? get() = current?.pkg

    fun show(info: Info) {
        current = info
        if (!showing) addView(info) else bind(info)
        scheduleTick()
    }

    fun update(info: Info) {
        if (!showing) return
        current = info
        bind(info)
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        val view = root ?: return
        if (!showing) return
        showing = false
        runCatching { windowManager.removeView(view) }
        root = null
        content = null
        countdown = null
        current = null
    }

    // Window setup
    private fun addView(info: Info) {
        val view = FrameLayout(context)
        view.layoutParams = ViewGroup.LayoutParams(MATCH, MATCH)
        view.setBackgroundColor(Color.parseColor(BlockPalette.BASE))

        val scroll = FrameLayout(context)
        view.addView(scroll)

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(26f), dp(40f), dp(26f), dp(30f))
        }
        scroll.addView(column)
        content = column

        val params = WindowManager.LayoutParams(
            MATCH, MATCH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        runCatching { windowManager.addView(view, params) }
            .onFailure {
                // No overlay permission: nothing we can do, stop trying.
                root = null
                return
            }

        root = view
        showing = true
        bind(info)
    }

    // Content
    private fun bind(info: Info) {
        if (info.decision.kind == BlockKind.LOCKDOWN) {
            bindLockdown(info)
            return
        }

        val column = content ?: return
        val accent = accentFor(info.rule.tier)
        column.removeAllViews()

        val iconBox = FrameLayout(context).apply {
            setBackground(rounded(Color.parseColor(BlockPalette.SURFACE), 22f))
        }
        val iconView = ImageView(context).apply {
            info.icon?.let { setImageDrawable(it) }
            setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
        }
        iconBox.addView(iconView, FrameLayout.LayoutParams(dp(72f), dp(72f)))
        column.addView(iconBox, linearParams(dp(72f), dp(72f), top = dp(4f)))

        column.addView(
            text(info.label, 14f, BlockPalette.TEXT_SECONDARY, Typeface.NORMAL),
            linearParams(top = dp(18f))
        )

        column.addView(
            text(info.decision.title, 30f, BlockPalette.TEXT, Typeface.BOLD),
            linearParams(top = dp(6f))
        )

        column.addView(
            text(info.decision.detail, 15f, BlockPalette.TEXT_SECONDARY, Typeface.NORMAL, center = true),
            linearParams(top = dp(10f))
        )

        if (info.rule.reason.isNotBlank()) {
            val note = "You told me: \u201C" + info.rule.reason + "\u201D"
            column.addView(
                text(note, 14f, accent, Typeface.ITALIC, center = true),
                linearParams(top = dp(18f))
            )
        }

        // Usage bar: only for a daily limit.
        if (info.decision.limitMin > 0) {
            val used = info.decision.usedMin.coerceAtMost(info.decision.limitMin)
            val bar = ProgressBar(
                context, null, android.R.attr.progressBarStyleHorizontal
            ).apply {
                max = info.decision.limitMin
                progress = used
                progressTintList = ColorStateList.valueOf(Color.parseColor(accent))
                progressBackgroundTintList =
                    ColorStateList.valueOf(Color.parseColor(BlockPalette.CARD))
                minimumHeight = dp(8f)
            }
            column.addView(bar, linearParams(top = dp(26f), height = dp(8f)))
            column.addView(
                text(
                    "$used of ${info.decision.limitMin} min " +
                        if (info.decision.kind == BlockKind.WEEK) "used in 7 days"
                        else "used today",
                    13f, BlockPalette.TEXT_SECONDARY, Typeface.NORMAL
                ),
                linearParams(top = dp(8f))
            )
        }

        countdown = text(
            "", 13f, BlockPalette.TEXT_MUTED, Typeface.NORMAL, center = true
        ).also { column.addView(it, linearParams(top = dp(6f))) }
        countdown?.text = countdownText(info)

        if (info.rule.tier == Tier.BRUTAL && info.decision.kind == BlockKind.SESSION) {
            column.addView(
                text(
                    "This app has no exit during a session. You set it that way.",
                    13f, BlockPalette.TEXT_FAINT, Typeface.NORMAL, center = true
                ),
                linearParams(top = dp(22f))
            )
        } else {
            val escape = text(
                "I need in", 15f, accent, Typeface.BOLD
            ).apply {
                gravity = Gravity.CENTER
                setBackground(rounded(Color.parseColor(BlockPalette.RAISED), 16f))
                setPadding(dp(24f), dp(14f), dp(24f), dp(14f))
                setOnClickListener { openKeypad(info) }
            }
            column.addView(escape, linearParams(top = dp(26f)))

            if (info.pass.canUseEmergency && info.decision.kind != BlockKind.SESSION) {
                val once = text(
                    "Use today's emergency - 10 minutes, once only",
                    13f, BlockPalette.TEXT_MUTED, Typeface.NORMAL
                ).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
                    setOnClickListener { onEmergency(info.pkg) }
                }
                column.addView(once, linearParams(top = dp(6f)))
            }
        }

        column.addView(
            text("You can always go home.", 12f, BlockPalette.TEXT_FAINT, Typeface.NORMAL, center = true),
            linearParams(top = dp(22f))
        )
        lastKeypad = null
    }

    /** The lockdown face of the overlay: no keypad, no passes, two better things to do. */
    private fun bindLockdown(info: Info) {
        val column = content ?: return
        column.removeAllViews()

        val iconBox = FrameLayout(context).apply {
            setBackground(rounded(Color.parseColor(BlockPalette.SURFACE), 22f))
        }
        val iconView = ImageView(context).apply {
            setImageResource(android.R.drawable.ic_lock_lock)
            setColorFilter(Color.parseColor(BlockPalette.TEXT))
            setPadding(dp(18f), dp(18f), dp(18f), dp(18f))
        }
        iconBox.addView(iconView, FrameLayout.LayoutParams(dp(72f), dp(72f)))
        column.addView(iconBox, linearParams(dp(72f), dp(72f), top = dp(4f)))

        column.addView(
            text("Lockdown", 30f, BlockPalette.TEXT, Typeface.BOLD),
            linearParams(top = dp(18f))
        )
        column.addView(
            text(
                info.decision.detail,
                15f, BlockPalette.TEXT_SECONDARY, Typeface.NORMAL, center = true
            ),
            linearParams(top = dp(10f))
        )

        countdown = text(
            "", 14f, BlockPalette.COUNTDOWN, Typeface.BOLD, center = true
        ).also { column.addView(it, linearParams(top = dp(14f))) }
        countdown?.text = countdownText(info)

        column.addView(
            text(
                "Every app on the phone is covered. These two stay open:",
                13f, BlockPalette.TEXT_MUTED, Typeface.NORMAL, center = true
            ),
            linearParams(top = dp(24f))
        )

        val read = text(
            "Read a book instead", 15f, BlockPalette.ESSENTIAL, Typeface.BOLD
        ).apply {
            gravity = Gravity.CENTER
            setBackground(rounded(Color.parseColor(BlockPalette.RAISED), 16f))
            setPadding(dp(24f), dp(14f), dp(24f), dp(14f))
            setOnClickListener {
                context.startActivity(
                    Intent(context, ReaderActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        column.addView(read, linearParams(width = MATCH, top = dp(12f)))

        val videos = text(
            "Watch a focus video", 15f, BlockPalette.MESSAGING, Typeface.BOLD
        ).apply {
            gravity = Gravity.CENTER
            setBackground(rounded(Color.parseColor(BlockPalette.RAISED), 16f))
            setPadding(dp(24f), dp(14f), dp(24f), dp(14f))
            setOnClickListener {
                context.startActivity(
                    Intent(context, FocusVideosActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        column.addView(videos, linearParams(width = MATCH, top = dp(10f)))

        column.addView(
            text(
                "To end it early, open MultiPass. That is a decision, not a slip.",
                12f, BlockPalette.TEXT_FAINT, Typeface.NORMAL, center = true
            ),
            linearParams(top = dp(22f))
        )
        column.addView(
            text("You can always go home.", 12f, BlockPalette.TEXT_FAINT, Typeface.NORMAL, center = true),
            linearParams(top = dp(6f))
        )
        lastKeypad = null
    }

    private fun openKeypad(info: Info) {
        val column = content ?: return
        val accent = accentFor(info.rule.tier)
        lastKeypad?.let { column.removeView(it) }
        val keypad = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackground(rounded(Color.parseColor(BlockPalette.KEYPAD), 24f))
            setPadding(dp(18f), dp(18f), dp(18f), dp(18f))
        }

        val entry = StringBuilder()
        val dots = text("", 22f, BlockPalette.TEXT, Typeface.BOLD).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.4f
        }
        val hint = text(
            "Enter your escape PIN, then OK", 13f, BlockPalette.TEXT_MUTED, Typeface.NORMAL, center = true
        )
        keypad.addView(dots, linearParams(height = dp(34f)))
        keypad.addView(hint, linearParams(top = dp(4f), bottom = dp(10f)))

        fun refresh() {
            dots.text = if (entry.isEmpty()) "· · · ·" else "●".repeat(entry.length)
        }
        refresh()

        fun submit() {
            if (throttle.isActive) {
                hint.text = "Too many tries. Wait ${throttle.remainingSeconds} s."
                return
            }
            if (entry.length < 4) {
                hint.text = "At least 4 digits."
                return
            }
            if (checkPin(entry.toString())) {
                throttle.onSuccess()
                onPassGranted(info.pkg)
            } else {
                throttle.onFailure()
                entry.clear()
                refresh()
                hint.text =
                    if (throttle.isActive) "Wrong. Wait ${throttle.remainingSeconds} s."
                    else "Wrong PIN. Try again."
            }
        }

        val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("⌫", "0", "OK"),
        )
        rows.forEach { row ->
            val rowView = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            row.forEach { key ->
                val isAction = key == "OK" || key == "⌫"
                val keyView = text(
                    key,
                    if (isAction) 15f else 22f,
                    if (key == "OK") accent else BlockPalette.TEXT,
                    if (isAction) Typeface.BOLD else Typeface.NORMAL
                ).apply {
                    gravity = Gravity.CENTER
                    setBackground(rounded(Color.parseColor(BlockPalette.SURFACE), 18f))
                    setOnClickListener {
                        when (key) {
                            "⌫" -> if (entry.isNotEmpty()) {
                                entry.deleteCharAt(entry.length - 1); refresh()
                            }
                            "OK" -> submit()
                            else -> {
                                if (throttle.isActive) {
                                    hint.text =
                                        "Too many tries. Wait ${throttle.remainingSeconds} s."
                                } else if (entry.length < 8) {
                                    // Submit only on OK. Auto-submitting at six digits
                                    // made 7- and 8-digit PINs impossible to enter: the
                                    // sixth digit failed and cleared the entry, locking
                                    // the user out of every blocked app.
                                    entry.append(key); refresh()
                                }
                            }
                        }
                    }
                }
                rowView.addView(keyView, linearParams(width = dp(64f), height = dp(56f), right = dp(10f)))
            }
            grid.addView(rowView, linearParams(top = dp(8f)))
        }
        keypad.addView(grid)

        keypad.addView(
            text("Not you? Go home.", 12f, BlockPalette.TEXT_FAINT, Typeface.NORMAL).apply {
                setPadding(dp(8f), dp(12f), dp(8f), dp(4f))
                setOnClickListener { onClose() }
            },
            linearParams(top = dp(8f))
        )

        column.addView(keypad, linearParams(top = dp(18f)))
        lastKeypad = keypad
    }

    // Countdown
    private fun scheduleTick() {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (!showing) return
                current?.let { countdown?.text = countdownText(it) }
                handler.postDelayed(this, 1_000L)
            }
        }, 1_000L)
    }

    private fun countdownText(info: Info): String {
        val now = System.currentTimeMillis()
        val next = info.decision.nextOpenAt
        val head = when (info.decision.kind) {
            BlockKind.SESSION -> "Session ends"
            BlockKind.LIMIT -> "Back tomorrow"
            BlockKind.WEEK -> "Weekly budget used"
            BlockKind.SCHEDULE -> "Next allowed day"
            BlockKind.QUIET -> "Quiet hours end"
            BlockKind.WINDOW -> "Opens"
            BlockKind.LOCKDOWN -> "Lockdown ends"
            null -> return ""
        }
        if (next == null) return head
        val left = next - now
        if (left <= 0) return "$head in a moment"
        return "$head at ${PolicyEngine.clock(next)} · ${timeShort(left)} left"
    }

    private fun timeShort(millis: Long): String {
        val mins = (millis / 60_000L).toInt()
        return if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
    }

    // Small view helpers
    private fun accentFor(tier: Tier): String = when (tier) {
        Tier.BRUTAL -> BlockPalette.BRUTAL
        Tier.HEAVY -> BlockPalette.HEAVY
        Tier.MESSAGING -> BlockPalette.MESSAGING
        Tier.ESSENTIAL -> BlockPalette.ESSENTIAL
        Tier.OTHER -> BlockPalette.OTHER
    }

    private fun text(
        value: String,
        sizeSp: Float,
        color: String,
        style: Int,
        center: Boolean = false,
    ): TextView = TextView(context).apply {
        text = value
        textSize = sizeSp
        setTextColor(Color.parseColor(color))
        setTypeface(typeface, style)
        gravity = if (center) Gravity.CENTER else Gravity.START
        includeFontPadding = false
        letterSpacing = 0.01f
        // Countdowns and clock times must not jitter as digits change.
        fontFeatureSettings = "tnum"
    }

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun linearParams(
        width: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
        height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
        top: Int = 0,
        bottom: Int = 0,
        right: Int = 0,
    ): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(width, height).apply {
            topMargin = top
            bottomMargin = bottom
            rightMargin = right
        }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics)
                .toInt()

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    }
}