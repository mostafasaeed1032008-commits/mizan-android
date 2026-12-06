package com.mizan.screenguard.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val MizanCanvas = Color(0xFF0B0F17)
val MizanSurface = Color(0xFF111827)
val MizanCard = Color(0xFF162032)
val MizanEmerald = Color(0xFF10B981)
val MizanGold = Color(0xFFF59E0B)
val MizanRed = Color(0xFFEF4444)
val MizanMuted = Color(0xFF94A3B8)
val MizanText = Color(0xFFF8FAFC)
val MizanLine = Color(0xFF243044)

private val MizanColors = darkColorScheme(
    primary = MizanEmerald,
    onPrimary = Color(0xFF04130D),
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = MizanGold,
    onSecondary = Color(0xFF1C1200),
    secondaryContainer = Color(0xFF4A3300),
    onSecondaryContainer = Color(0xFFFEF3C7),
    background = MizanCanvas,
    onBackground = MizanText,
    surface = MizanSurface,
    onSurface = MizanText,
    surfaceVariant = MizanCard,
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = MizanLine,
    error = MizanRed,
    onError = Color.White
)

private val MizanTypography = Typography(
    displaySmall = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
)

private val MizanShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp)
)

@Composable
fun MizanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MizanColors,
        typography = MizanTypography,
        shapes = MizanShapes,
        content = content
    )
}
