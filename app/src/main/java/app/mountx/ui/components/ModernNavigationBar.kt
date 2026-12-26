package app.mountx.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mountx.ui.navigation.Screen
import app.mountx.ui.theme.AdaptiveWidthClass
import app.mountx.ui.theme.DarkBackground
import app.mountx.ui.theme.DarkSurface
import app.mountx.ui.theme.HyperCyan
import app.mountx.ui.theme.HyperCyanBright
import app.mountx.ui.theme.LocalMountXAdaptive
import app.mountx.ui.theme.MountXTheme

/**
 * Modern Floating Cyber Pill Dock Navigation Bar.
 *
 * Design Specifications:
 * - Floating capsule island with 26dp rounded corners and subtle cyber border.
 * - Anti-Lag Architecture: Fixed structural slot per tab (zero dynamic layout shift)
 *   guaranteeing instant, stutter-free 120 FPS tab switching.
 * - Icon: 22dp, Label: 10.5sp Bold/Medium, Micro Cyber LED indicator dot.
 * - Active State: HyperCyan capsule background with glowing cyan LED pill.
 * - Inactive State: Muted onSurfaceVariant with transparent LED slot.
 * - Accessible 48x48dp minimum touch target with tactile haptic response.
 */
@Composable
fun ModernNavigationBar(
    screens: List<Screen>,
    currentRoute: String?,
    onNavigate: (Screen) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val adaptive = LocalMountXAdaptive.current
    val isNarrow = adaptive.widthClass == AdaptiveWidthClass.NARROW
    val barShape = RoundedCornerShape(26.dp)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val dockBgColor = if (isDark) Color(0xFF131620) else Color(0xFFFAF8F5)
    val dockBorderColor = if (isDark) Color(0xFF232838) else Color(0xFFD6D3CD)
    val shadowSpotColor = if (isDark) HyperCyan.copy(alpha = 0.15f) else Color(0xFF57534E).copy(alpha = 0.08f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = if (isNarrow) 8.dp else 14.dp, vertical = 8.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .shadow(elevation = 8.dp, shape = barShape, spotColor = shadowSpotColor)
                .border(
                    width = 1.dp,
                    color = dockBorderColor,
                    shape = barShape
                ),
            shape = barShape,
            color = dockBgColor,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (isNarrow) 3.dp else 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                screens.forEach { screen ->
                    val selected = currentRoute == screen.route

                    CyberNavItem(
                        screen = screen,
                        selected = selected,
                        onClick = {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigate(screen)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CyberNavItem(
    screen: Screen,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val adaptive = LocalMountXAdaptive.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val activeColor = if (isDark) HyperCyanBright else Color(0xFF4F46E5)
    val inactiveColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.60f) else Color(0xFF78716C)
    val activePillBg = if (isDark) HyperCyan.copy(alpha = 0.14f) else Color(0xFFEDE9FE)

    val containerColor = if (selected) activePillBg else Color.Transparent
    val contentColor = if (selected) activeColor else inactiveColor
    val ledDotColor = if (selected) activeColor else Color.Transparent

    Box(
        modifier = modifier
            .fillMaxHeight()
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = if (adaptive.widthClass == AdaptiveWidthClass.NARROW) 1.dp else 4.dp, vertical = 2.dp)
        ) {
            Icon(
                imageVector = if (selected) screen.icon else screen.unselectedIcon,
                contentDescription = stringResource(screen.titleRes),
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )

            Spacer(modifier = Modifier.height(2.dp))

            val labelFontSize = when {
                adaptive.widthDp <= 340 || adaptive.fontScale >= 1.25f -> 9.sp
                adaptive.widthClass == AdaptiveWidthClass.NARROW -> 9.5.sp
                else -> 10.5.sp
            }
            Text(
                text = stringResource(screen.titleRes),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = labelFontSize,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = (-0.1).sp
                ),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Micro Cyber LED indicator bar/dot
            Box(
                modifier = Modifier
                    .size(width = 12.dp, height = 2.5.dp)
                    .clip(CircleShape)
                    .background(ledDotColor)
            )
        }
    }
}

// ── Jetpack Compose Previews ──

@Preview(name = "Figma Nav Bar - Dark Theme (Dashboard Active)", showBackground = true)
@Composable
private fun FigmaNavigationBarPreviewDarkDashboard() {
    MountXTheme(dynamicColor = false) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            ModernNavigationBar(
                screens = Screen.bottomNavItems,
                currentRoute = Screen.Dashboard.route,
                onNavigate = {}
            )
        }
    }
}

@Preview(name = "Figma Nav Bar - Dark Theme (Storage Active)", showBackground = true)
@Composable
private fun FigmaNavigationBarPreviewDarkStorage() {
    MountXTheme(dynamicColor = false) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            ModernNavigationBar(
                screens = Screen.bottomNavItems,
                currentRoute = Screen.Storage.route,
                onNavigate = {}
            )
        }
    }
}

@Preview(name = "Figma Nav Bar - Light Theme", showBackground = true)
@Composable
private fun FigmaNavigationBarPreviewLight() {
    MountXTheme(dynamicColor = false) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            ModernNavigationBar(
                screens = Screen.bottomNavItems,
                currentRoute = Screen.Games.route,
                onNavigate = {}
            )
        }
    }
}

@Preview(
    name = "Figma Nav Bar - Ultra Tall Screen (1080x2460)",
    device = "spec:width=1080px,height=2460px,dpi=420",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun FigmaNavigationBarPreviewUltraTall() {
    MountXTheme(dynamicColor = false) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            ModernNavigationBar(
                screens = Screen.bottomNavItems,
                currentRoute = Screen.Logs.route,
                onNavigate = {}
            )
        }
    }
}

