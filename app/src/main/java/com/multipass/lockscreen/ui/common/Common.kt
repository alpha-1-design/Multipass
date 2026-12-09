package com.multipass.lockscreen.ui.common

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.multipass.lockscreen.data.Tier

fun appIconBitmap(context: Context, pkg: String, size: Int = 128): ImageBitmap? = try {
    context.packageManager.getApplicationIcon(pkg).toBitmap(size, size).asImageBitmap()
} catch (_: Exception) {
    null
}

fun fmtMin(min: Int): String {
    if (min <= 0) return "0 min"
    if (min < 60) return "$min min"
    val h = min / 60
    val m = min % 60
    return if (m == 0) "$h h" else "$h h $m min"
}

fun tierColor(tier: Tier): Color = when (tier) {
    Tier.BRUTAL -> Color(0xFFFF5C7A)
    Tier.HEAVY -> Color(0xFFFFB020)
    Tier.MESSAGING -> Color(0xFF34C7A8)
    Tier.ESSENTIAL -> Color(0xFF4EA8FF)
    Tier.OTHER -> Color(0xFF9B8CFF)
}

fun tierLabel(tier: Tier): String = when (tier) {
    Tier.BRUTAL -> "Endless feed"
    Tier.HEAVY -> "Heavy"
    Tier.MESSAGING -> "Messages"
    Tier.ESSENTIAL -> "Needed"
    Tier.OTHER -> "Your rule"
}

@Composable
fun AppIcon(pkg: String, size: Dp = 44.dp) {
    val context = LocalContext.current
    val bitmap = remember(pkg, size) { appIconBitmap(context, pkg) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(size / 4)),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(size / 4))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
    }
}

@Composable
fun TierChip(tier: Tier) {
    val color = tierColor(tier)
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
    ) {
        Text(
            text = tierLabel(tier),
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
