package com.lagradost.cloudstream4.theme

import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class CloudStreamThemeMode {
    /** "Black" standard dark, #111111 backgrounds */
    Dark,

    /** "Amoled" / "AmoledLight" pure black (#000000) */
    Amoled,

    /** "AmoledLight" pure black (#000000) */
    AmoledLight,

    /** "Light" white/gray backgrounds, dark text */
    Light,

    /** "Dracula" */
    Dracula,

    /** "Lavender" */
    Lavender,

    /** "SilentBlue" */
    SilentBlue,

    /** "System" resolved on each platform via [isSystemInDarkTheme] */
    FollowSystem,

    /**
     * Uses platform dynamic color system, Material You on Android 12+,
     * falls back to [Dark] on unsupported platforms.
     */
    Dynamic,
}

@Composable
fun modeToTheme(mode : CloudStreamThemeMode, primaryColor: CloudStreamPrimaryColor) : CloudStreamColorScheme {
    val dynamicTheme = DeviceTheme.resolveDynamicTheme()
    val dynamicPrimary = DeviceTheme.resolveDynamicPrimaryColor()
    val dynamicSecondary = DeviceTheme.resolveDynamicSecondaryColor()
    val systemDark = isSystemInDarkTheme()
    val color = remember(mode, primaryColor, systemDark, dynamicTheme, dynamicPrimary, dynamicSecondary) {
        val base = when (mode) {
            CloudStreamThemeMode.Dark -> darkScheme()
            CloudStreamThemeMode.Amoled -> amoledScheme()
            CloudStreamThemeMode.AmoledLight -> amoledLightScheme()
            CloudStreamThemeMode.Light -> lightScheme()
            CloudStreamThemeMode.Dracula -> draculaScheme()
            CloudStreamThemeMode.Lavender -> lavenderScheme()
            CloudStreamThemeMode.SilentBlue -> silentBlueScheme()
            CloudStreamThemeMode.FollowSystem -> if (systemDark) darkScheme() else lightScheme()
            CloudStreamThemeMode.Dynamic -> dynamicTheme
        }
        when {
            mode == CloudStreamThemeMode.Dynamic -> base
            primaryColor == CloudStreamPrimaryColor.DYNAMIC -> base.copy(primary = dynamicPrimary)
            primaryColor == CloudStreamPrimaryColor.DYNAMIC_TWO -> base.copy(primary = dynamicSecondary)
            else -> base.copy(primary = primaryColor.color)
        }
    }
    return color
}

/**
 * The blending helpers the scheme needs. Dark themes cannot use the raw brand colour
 * for text or accents: #3D50FA on a #111111 background is almost unreadable, so the
 * accent is lifted towards white the way Material's own dark tones are.
 */
private fun Color.lifted(toward: Color, amount: Float) = Color(
    red = red + (toward.red - red) * amount,
    green = green + (toward.green - green) * amount,
    blue = blue + (toward.blue - blue) * amount,
    alpha = alpha,
)

private fun CloudStreamColorScheme.toMaterial3ColorScheme(): ColorScheme {
    // Material3 fills every slot that is not given with its own purple baseline, and
    // components reach for slots like surfaceContainerHighest and secondaryContainer.
    // Those unfilled slots are what made the window look like two designs stitched
    // together, so every container is mapped onto the palette here.
    val accent = if (isLight) primary else primary.lifted(Color.White, 0.45f)
    val onAccent = if (isLight) Color.White else Color(0xFF101014)
    val selected = accent.copy(alpha = if (isLight) 0.14f else 0.22f)
    val outline = onSurfaceVariant
    val divider = onSurfaceVariant.copy(alpha = 0.45f)

    return if (isLight) lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = selected,
        onPrimaryContainer = onBackground,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = selected,
        onSecondaryContainer = onBackground,
        tertiary = accent,
        onTertiary = onAccent,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onBackground,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = background,
        surfaceContainerLow = surface,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceVariant,
        surfaceContainerHighest = surfaceVariant,
        surfaceDim = surfaceVariant,
        surfaceBright = background,
        surfaceTint = accent,
        outline = outline,
        outlineVariant = divider,
    ) else darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = selected,
        onPrimaryContainer = onBackground,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = selected,
        onSecondaryContainer = onBackground,
        tertiary = accent,
        onTertiary = onAccent,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onBackground,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = background,
        surfaceContainerLow = surfaceContainer,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceVariant,
        surfaceContainerHighest = surfaceVariant,
        surfaceDim = background,
        surfaceBright = surfaceVariant,
        surfaceTint = accent,
        outline = outline,
        outlineVariant = divider,
    )
}

internal val LocalSharedInfiniteTransition = staticCompositionLocalOf<InfiniteTransition> { throw NotImplementedError() }

/**
 * Global synchronized animation, so many items in e.g. a LazyList can animate at the same time,
 * even if they appeared at different times
 * */
@Composable
@ReadOnlyComposable
fun MaterialTheme.infiniteSharedTransition() = LocalSharedInfiniteTransition.current

@Composable
fun CloudStreamPreviewTheme(content: @Composable () -> Unit) {
    CloudStreamTheme(content = content)
}

@Composable
fun CloudStreamTheme(
    mode: CloudStreamThemeMode = CloudStreamThemeMode.FollowSystem,
    primaryColor: CloudStreamPrimaryColor = CloudStreamPrimaryColor.NORMAL,
    content: @Composable () -> Unit,
) {
    val csColors = modeToTheme(mode, primaryColor)
    val globalTransition = rememberInfiniteTransition(label = "GlobalSharedTransition")
    // We do not provide csColors as a global, because people should use MaterialTheme directly instead
    CompositionLocalProvider(
        LocalSharedInfiniteTransition provides globalTransition,
        // Nothing in Material3 hands a content colour down by itself; without this every
        // plain Text draws in Compose's default black, which is invisible on a dark theme.
        LocalContentColor provides csColors.onBackground,
    ) {
        MaterialTheme(
            colorScheme = csColors.toMaterial3ColorScheme(),
            content = content,
            typography = AppFont.typography
        )
    }
}