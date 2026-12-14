package com.roopesh.pocketmedic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colors from the PocketMedic design mockups, the same as the iOS app. */
object Palette {
    val teal = Color(0xFF0F6E66)
    val tealDark = Color(0xFF0B5C55)
    val tealTint = Color(0xFFE3EFEC)
    val ink = Color(0xFF14211F)
    val muted = Color(0xFF4F5D5A)
    val ground = Color(0xFFF5F6F3)
    val line = Color(0xFFE1E5E1)
    val warnFill = Color(0xFFFDF1E4)
    val warnText = Color(0xFF7A3D06)
    val voiceGround = Color(0xFF0F2E2B)
    val voiceAccent = Color(0xFF7FD1C3)
    val voiceMuted = Color(0xFFBFE0DA)
    val field = Color(0xFFF0F2EF)

    const val DISCLAIMER = "For information only, not a diagnosis. In an emergency, call 911."
}

/** The design uses fixed light colors, so the app stays light even when the phone is in dark mode. */
@Composable
fun PocketMedicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Palette.teal,
            onPrimary = Color.White,
            primaryContainer = Palette.tealTint,
            onPrimaryContainer = Palette.tealDark,
            background = Palette.ground,
            onBackground = Palette.ink,
            surface = Color.White,
            onSurface = Palette.ink,
            onSurfaceVariant = Palette.muted,
            outline = Palette.line,
            error = Palette.warnText,
        ),
        content = content,
    )
}

/** The small "On-device · Offline" pill. */
@Composable
fun OfflineBadge(dark: Boolean = false) {
    val fg = if (dark) Palette.voiceMuted else Palette.tealDark
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .background(if (dark) Color.White.copy(alpha = 0.1f) else Palette.tealTint, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
        Text("On-device · Offline", color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
