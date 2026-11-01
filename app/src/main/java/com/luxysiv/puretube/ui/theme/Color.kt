package com.luxysiv.puretube.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// Bảng màu thương hiệu (dùng cho HUD trình phát, hiệu ứng và fallback theme).
// ---------------------------------------------------------------------------
val CrimsonPrimary = Color(0xFFFF2D55)
val CrimsonDark = Color(0xFFD61A3C)
val CrimsonGlow = Color(0xFFFF4D6D)
val AccentGold = Color(0xFFFBBF24)
val EmeraldShield = Color(0xFF10B981)
val BlueAccent = Color(0xFF38BDF8)

// Màu tối cũ — vẫn giữ để HUD trình phát luôn có nền đen ổn định.
val PureBlack = Color(0xFF090A0F)
val ObsidianDark = Color(0xFF11131A)
val SurfaceCard = Color(0xFF181B24)
val SurfaceCardElevated = Color(0xFF222634)
val SurfaceBorder = Color(0xFF2C3244)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

// ---------------------------------------------------------------------------
// Fallback Material You palette khi thiết bị không hỗ trợ màu động (< Android 12).
// Sắc đỏ thương hiệu được chuyển thành hệ tonal Material 3 đầy đủ.
// ---------------------------------------------------------------------------
internal val BrandLightScheme = lightColorScheme(
    primary = Color(0xFFB80033),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9DE),
    onPrimaryContainer = Color(0xFF400011),
    secondary = Color(0xFF77565A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFD9DE),
    onSecondaryContainer = Color(0xFF2C1418),
    tertiary = Color(0xFF755A2F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA6),
    onTertiaryContainer = Color(0xFF271900),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFFF8F7),
    onBackground = Color(0xFF201A1B),
    surface = Color(0xFFFFF8F7),
    onSurface = Color(0xFF201A1B),
    surfaceVariant = Color(0xFFF2DDDF),
    onSurfaceVariant = Color(0xFF514345),
    outline = Color(0xFF837375),
    outlineVariant = Color(0xFFD5C2C4),
    surfaceDim = Color(0xFFE8D6D7),
    surfaceBright = Color(0xFFFFF8F7),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF0F0),
    surfaceContainer = Color(0xFFFCEAEB),
    surfaceContainerHigh = Color(0xFFF6E4E5),
    surfaceContainerHighest = Color(0xFFF0DEDF),
    inverseSurface = Color(0xFF362F30),
    inverseOnSurface = Color(0xFFFBEDEE),
    inversePrimary = Color(0xFFFFB3BC),
    scrim = Color(0xFF000000)
)

internal val BrandDarkScheme = darkColorScheme(
    primary = Color(0xFFFFB3BC),
    onPrimary = Color(0xFF66001B),
    primaryContainer = Color(0xFF91002A),
    onPrimaryContainer = Color(0xFFFFD9DE),
    secondary = Color(0xFFE6BDC1),
    onSecondary = Color(0xFF44292D),
    secondaryContainer = Color(0xFF5C3F43),
    onSecondaryContainer = Color(0xFFFFD9DE),
    tertiary = Color(0xFFE6C28C),
    onTertiary = Color(0xFF412D04),
    tertiaryContainer = Color(0xFF5A4319),
    onTertiaryContainer = Color(0xFFFFDEA6),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF181112),
    onBackground = Color(0xFFEDDFDF),
    surface = Color(0xFF181112),
    onSurface = Color(0xFFEDDFDF),
    surfaceVariant = Color(0xFF514345),
    onSurfaceVariant = Color(0xFFD5C2C4),
    outline = Color(0xFF9E8C8E),
    outlineVariant = Color(0xFF514345),
    surfaceDim = Color(0xFF181112),
    surfaceBright = Color(0xFF3F3738),
    surfaceContainerLowest = Color(0xFF120C0D),
    surfaceContainerLow = Color(0xFF20191A),
    surfaceContainer = Color(0xFF241D1E),
    surfaceContainerHigh = Color(0xFF2F2728),
    surfaceContainerHighest = Color(0xFF3A3132),
    inverseSurface = Color(0xFFEDDFDF),
    inverseOnSurface = Color(0xFF362F30),
    inversePrimary = Color(0xFFB80033),
    scrim = Color(0xFF000000)
)
