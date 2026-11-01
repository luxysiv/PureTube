package com.luxysiv.puretube.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// Bảng màu YouTube. Ứng dụng cá nhân nên dùng trực tiếp tông màu quen thuộc:
// nền trắng/đen, chữ đen/trắng, điểm nhấn đỏ và liên kết xanh.
// ---------------------------------------------------------------------------
val YouTubeRed = Color(0xFFFF0000)
val YouTubeRedPressed = Color(0xFFCC0000)
val YouTubeBlue = Color(0xFF065FD4)
val YouTubeBlueDark = Color(0xFF3EA6FF)

val YouTubeBlack = Color(0xFF0F0F0F)
val YouTubeWhite = Color(0xFFFFFFFF)
val YouTubeGrey = Color(0xFF606060)
val YouTubeGreyDark = Color(0xFFAAAAAA)

// Giữ tên cũ để các thành phần HUD/trình phát không phải sửa hàng loạt.
val CrimsonPrimary = YouTubeRed
val CrimsonDark = YouTubeRedPressed
val CrimsonGlow = Color(0xFFFF4D4D)
val AccentGold = Color(0xFFFBC02D)
val EmeraldShield = Color(0xFF2BA640)
val BlueAccent = YouTubeBlueDark

val PureBlack = Color(0xFF000000)
val ObsidianDark = YouTubeBlack
val SurfaceCard = Color(0xFF212121)
val SurfaceCardElevated = Color(0xFF272727)
val SurfaceBorder = Color(0xFF3F3F3F)
val TextPrimary = Color(0xFFF1F1F1)
val TextSecondary = YouTubeGreyDark
val TextMuted = Color(0xFF717171)

internal val BrandLightScheme = lightColorScheme(
    primary = YouTubeRed,
    onPrimary = YouTubeWhite,
    primaryContainer = YouTubeRed,
    onPrimaryContainer = YouTubeWhite,
    secondary = YouTubeGrey,
    onSecondary = YouTubeWhite,
    secondaryContainer = Color(0xFFF2F2F2),
    onSecondaryContainer = YouTubeBlack,
    tertiary = YouTubeBlue,
    onTertiary = YouTubeWhite,
    tertiaryContainer = Color(0xFFDDEBFF),
    onTertiaryContainer = Color(0xFF001D36),
    error = Color(0xFFCC0000),
    onError = YouTubeWhite,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = YouTubeWhite,
    onBackground = YouTubeBlack,
    surface = YouTubeWhite,
    onSurface = YouTubeBlack,
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = YouTubeGrey,
    outline = Color(0xFF909090),
    outlineVariant = Color(0xFFE5E5E5),
    surfaceDim = Color(0xFFE5E5E5),
    surfaceBright = YouTubeWhite,
    surfaceContainerLowest = YouTubeWhite,
    surfaceContainerLow = Color(0xFFF9F9F9),
    surfaceContainer = Color(0xFFF2F2F2),
    surfaceContainerHigh = Color(0xFFE5E5E5),
    surfaceContainerHighest = Color(0xFFD9D9D9),
    inverseSurface = Color(0xFF212121),
    inverseOnSurface = Color(0xFFF1F1F1),
    inversePrimary = Color(0xFFFF4D4D),
    scrim = YouTubeBlack
)

internal val BrandDarkScheme = darkColorScheme(
    primary = YouTubeRed,
    onPrimary = YouTubeWhite,
    primaryContainer = Color(0xFF3D0000),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = YouTubeGreyDark,
    onSecondary = YouTubeBlack,
    secondaryContainer = Color(0xFF272727),
    onSecondaryContainer = Color(0xFFF1F1F1),
    tertiary = YouTubeBlueDark,
    onTertiary = Color(0xFF003258),
    tertiaryContainer = Color(0xFF00497D),
    onTertiaryContainer = Color(0xFFD1E4FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = YouTubeBlack,
    onBackground = Color(0xFFF1F1F1),
    surface = YouTubeBlack,
    onSurface = Color(0xFFF1F1F1),
    surfaceVariant = Color(0xFF272727),
    onSurfaceVariant = YouTubeGreyDark,
    outline = Color(0xFF717171),
    outlineVariant = Color(0xFF3F3F3F),
    surfaceDim = Color(0xFF0F0F0F),
    surfaceBright = Color(0xFF313131),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0F0F0F),
    surfaceContainer = Color(0xFF181818),
    surfaceContainerHigh = Color(0xFF212121),
    surfaceContainerHighest = Color(0xFF272727),
    inverseSurface = Color(0xFFF1F1F1),
    inverseOnSurface = Color(0xFF0F0F0F),
    inversePrimary = Color(0xFFB80000),
    scrim = Color(0xFF000000)
)
