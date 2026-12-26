package app.mountx.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Width classes calibrated for narrow high-DPI phones (320-360dp),
 * standard phones (361-599dp), and tablets / landscape split views (600dp+).
 */
enum class AdaptiveWidthClass {
    NARROW,
    COMPACT,
    MEDIUM,
    EXPANDED
}

@Immutable
data class MountXAdaptiveMetrics(
    val widthDp: Int,
    val heightDp: Int,
    val fontScale: Float,
    val widthClass: AdaptiveWidthClass,
    val isLandscape: Boolean,
    val pagePadding: Dp,
    val cardPadding: Dp,
    val itemSpacing: Dp,
    val minTouchTarget: Dp,
    val dialogWidthFraction: Float,
    val stackActionButtons: Boolean
)

val LocalMountXAdaptive = staticCompositionLocalOf {
    computeAdaptiveMetrics(widthDp = 411, heightDp = 915, fontScale = 1.0f)
}

internal fun computeAdaptiveMetrics(
    widthDp: Int,
    heightDp: Int,
    fontScale: Float
): MountXAdaptiveMetrics {
    val safeFont = fontScale.coerceIn(0.85f, 2.0f)
    val effectiveWidth = (widthDp / safeFont).toInt()
    val widthClass = when {
        widthDp <= 360 -> AdaptiveWidthClass.NARROW
        widthDp < 600 -> AdaptiveWidthClass.COMPACT
        widthDp < 840 -> AdaptiveWidthClass.MEDIUM
        else -> AdaptiveWidthClass.EXPANDED
    }
    val pagePadding = when (widthClass) {
        AdaptiveWidthClass.NARROW -> 12.dp
        AdaptiveWidthClass.COMPACT -> 14.dp
        AdaptiveWidthClass.MEDIUM -> 20.dp
        AdaptiveWidthClass.EXPANDED -> 24.dp
    }
    val cardPadding = when (widthClass) {
        AdaptiveWidthClass.NARROW -> 12.dp
        AdaptiveWidthClass.COMPACT -> 14.dp
        AdaptiveWidthClass.MEDIUM -> 16.dp
        AdaptiveWidthClass.EXPANDED -> 18.dp
    }
    val dialogWidthFraction = when (widthClass) {
        AdaptiveWidthClass.NARROW -> 0.96f
        AdaptiveWidthClass.COMPACT -> 0.92f
        AdaptiveWidthClass.MEDIUM -> 0.78f
        AdaptiveWidthClass.EXPANDED -> 0.62f
    }
    return MountXAdaptiveMetrics(
        widthDp = widthDp,
        heightDp = heightDp,
        fontScale = safeFont,
        widthClass = widthClass,
        isLandscape = widthDp > heightDp,
        pagePadding = pagePadding,
        cardPadding = cardPadding,
        itemSpacing = if (widthClass == AdaptiveWidthClass.NARROW) 8.dp else 10.dp,
        minTouchTarget = 48.dp,
        dialogWidthFraction = dialogWidthFraction,
        stackActionButtons = effectiveWidth < 340
    )
}

@Composable
fun rememberMountXAdaptiveMetrics(): MountXAdaptiveMetrics {
    val config = LocalConfiguration.current
    return remember(config.screenWidthDp, config.screenHeightDp, config.fontScale) {
        computeAdaptiveMetrics(
            widthDp = config.screenWidthDp,
            heightDp = config.screenHeightDp,
            fontScale = config.fontScale
        )
    }
}
