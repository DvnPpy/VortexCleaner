package com.vortex.cleaner.ui.theme

import androidx.compose.ui.graphics.Color
import com.vortex.cleaner.data.local.entity.FileCategory

// True AMOLED Dark Mode Palette
val AmoledBlack = Color(0xFF000000)
val VortexSurface = Color(0xFF101014)
val VortexSurfaceVariant = Color(0xFF1A1A22)
val VortexBorder = Color(0xFF262630)

val NeonCyan = Color(0xFF00E5FF)
val NeonCyanDim = Color(0xFF0097A7)
val ElectricViolet = Color(0xFF7C4DFF)
val VortexError = Color(0xFFFF5252)
val VortexSuccess = Color(0xFF00E676)
val VortexWarning = Color(0xFFFFB300)

val TextPrimary = Color(0xFFF4F6FA)
val TextSecondary = Color(0xFF9EA3B5)
val TextMuted = Color(0xFF6B7085)

// WizTree-style Category Colors
fun FileCategory.accentColor(): Color = when (this) {
    FileCategory.IMAGES -> Color(0xFF00E5FF)     // Neon Cyan
    FileCategory.VIDEOS -> Color(0xFF7C4DFF)     // Electric Violet
    FileCategory.AUDIO -> Color(0xFF00E676)      // Emerald Neon
    FileCategory.DOCUMENTS -> Color(0xFF448AFF)  // Azure Blue
    FileCategory.APKS -> Color(0xFFFF9100)       // Vivid Orange
    FileCategory.ARCHIVES -> Color(0xFFFFD740)   // Amber Gold
    FileCategory.CACHE -> Color(0xFFFF5252)      // Alert Red
    FileCategory.LOGS -> Color(0xFFFF4081)       // Hot Pink
    FileCategory.OTHERS -> Color(0xFF78909C)     // Slate Grey
}
