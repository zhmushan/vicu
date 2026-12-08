package com.zhmushan.vicu.core.designsystem

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

@Immutable
data class VicuSpacing(
    val pageHorizontal: Dp = 20.dp,
    val pageTop: Dp = 12.dp,
    val pageBottom: Dp = 36.dp,
    val section: Dp = 24.dp,
    val group: Dp = 12.dp,
    val rowVertical: Dp = 14.dp,
    val cardRadius: Dp = 18.dp,
    val chipRadius: Dp = 20.dp,
    val focusBorderWidth: Dp = 1.5.dp,
    val minTouchTarget: Dp = 48.dp,
    val floatingPillBarClearance: Dp = 116.dp,
)

private val LocalVicuColors = staticCompositionLocalOf { VicuColorTokens.LightColors }
private val LocalVicuTypography = staticCompositionLocalOf { VicuTypography.Default }
private val LocalVicuSpacing = staticCompositionLocalOf { VicuSpacing() }

object VicuTheme {
    val colors: VicuColors
        @Composable
        @ReadOnlyComposable
        get() = LocalVicuColors.current

    val typography: VicuTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalVicuTypography.current

    val spacing: VicuSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalVicuSpacing.current
}

@Composable
fun VicuTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val vicuColors = if (darkTheme) VicuColorTokens.DarkColors else VicuColorTokens.LightColors
    val spacing = remember { VicuSpacing() }

    val materialColors = if (darkTheme) {
        darkColorScheme(
            primary = vicuColors.brandText,
            onPrimary = vicuColors.actionPrimaryForeground,
            background = vicuColors.pageBackground,
            onBackground = vicuColors.textPrimary,
            surface = vicuColors.groupedSurface,
            onSurface = vicuColors.textPrimary,
            surfaceVariant = vicuColors.chipMutedFill,
            onSurfaceVariant = vicuColors.textSecondary,
            outline = vicuColors.divider,
            error = vicuColors.negative,
        )
    } else {
        lightColorScheme(
            primary = vicuColors.brandText,
            onPrimary = vicuColors.brandForeground,
            background = vicuColors.pageBackground,
            onBackground = vicuColors.textPrimary,
            surface = vicuColors.groupedSurface,
            onSurface = vicuColors.textPrimary,
            surfaceVariant = vicuColors.chipMutedFill,
            onSurfaceVariant = vicuColors.textSecondary,
            outline = vicuColors.divider,
            error = vicuColors.negative,
        )
    }

    CompositionLocalProvider(
        LocalVicuColors provides vicuColors,
        LocalVicuTypography provides VicuTypography.Default,
        LocalVicuSpacing provides spacing,
    ) {
        MaterialTheme(
            colorScheme = materialColors,
            content = content,
        )
    }
}

/**
 * Standard content padding for scrollable pages overlaid by the floating bottom [VicuGlassPillBar].
 * Ensures the final card and action rows scroll completely clear of the pill bar and system nav bar.
 */
@Composable
fun vicuFloatingBarContentPadding(
    horizontal: Dp = VicuTheme.spacing.pageHorizontal,
    top: Dp = VicuTheme.spacing.pageTop,
    extraBottom: Dp = 16.dp,
): PaddingValues {
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return PaddingValues(
        start = horizontal,
        end = horizontal,
        top = top,
        bottom = navBarBottom + VicuTheme.spacing.floatingPillBarClearance + extraBottom,
    )
}

/**
 * Borderless grouped card using surface brightness contrast on `pageBackground`.
 * Resting borders are omitted by design; `focusedBorderColor` applies only when an input card has focus.
 */
@Composable
fun VicuCard(
    modifier: Modifier = Modifier,
    focusedBorderColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = VicuTheme.colors
    val spacing = VicuTheme.spacing
    val border = focusedBorderColor?.let { BorderStroke(spacing.focusBorderWidth, it) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(spacing.cardRadius),
        color = colors.groupedSurface,
        contentColor = colors.textPrimary,
        border = border,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun VicuCardDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.5.dp,
        color = VicuTheme.colors.divider,
    )
}

/**
 * Layered geometric V brand mark echoing iOS `Resources/AppIcon.icon`:
 * coral-red downward dip bar in back + emerald upward rally bar in front, meeting at a concentric vertex.
 */
@Composable
fun VicuBrandMark(
    modifier: Modifier = Modifier,
) {
    val surfaceTint = VicuTheme.colors.brandSurfaceTint
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(surfaceTint),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize().padding(6.dp)) {
            val w = size.width
            val h = size.height
            val strokeWidth = w * 0.24f
            val vertex = Offset(w * 0.50f, h * 0.80f)
            val leftTop = Offset(w * 0.18f, h * 0.22f)
            val rightTop = Offset(w * 0.82f, h * 0.18f)

            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(VicuColorTokens.DipCoralStart, VicuColorTokens.DipCoralEnd),
                    start = leftTop,
                    end = vertex,
                ),
                start = leftTop,
                end = vertex,
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )

            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(VicuColorTokens.RallyMintStart, VicuColorTokens.RallyEmeraldEnd),
                    start = rightTop,
                    end = vertex,
                ),
                start = vertex,
                end = rightTop,
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * Pure policy deciding whether hardware RenderEffect glass should remain active.
 */
object VicuGlassPolicy {
    fun shouldEnableGlass(
        sdkInt: Int,
        isLowRamDevice: Boolean,
        isPowerSaveMode: Boolean,
        isJankDegraded: Boolean = false,
    ): Boolean = sdkInt >= Build.VERSION_CODES.S && !isLowRamDevice && !isPowerSaveMode && !isJankDegraded
}

/**
 * Evaluates whether hardware RenderEffect glass should remain active on this device right now.
 * Automatically downgrades on pre-API-31 devices, low-RAM targets, active Battery Saver, or frame drops.
 */
@Composable
fun rememberVicuGlassSupported(isJankDegraded: Boolean = false): Boolean {
    val context = LocalContext.current
    val activityManager = remember(context) {
        context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    }
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    val isLowRamDevice = remember(activityManager) {
        activityManager?.isLowRamDevice == true
    }
    var isPowerSaveMode by remember(powerManager) {
        mutableStateOf(powerManager?.isPowerSaveMode == true)
    }

    DisposableEffect(context, powerManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                isPowerSaveMode = powerManager?.isPowerSaveMode == true
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        isPowerSaveMode = powerManager?.isPowerSaveMode == true
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    return VicuGlassPolicy.shouldEnableGlass(
        sdkInt = Build.VERSION.SDK_INT,
        isLowRamDevice = isLowRamDevice,
        isPowerSaveMode = isPowerSaveMode,
        isJankDegraded = isJankDegraded,
    )
}

/**
 * Theme-tuned frosted glass tint/backdrop/scrim parameters for floating chrome.
 * Light mode carries a firmer translucent milk scrim so scrolled dark card text beneath
 * the bar remains softly diffused rather than bleeding through labels and icons.
 */
@Immutable
data class VicuGlassSurfaceSpec(
    val tintColor: Color,
    val backgroundColor: Color,
    val overlayScrim: Color,
    val borderColor: Color,
    val fallbackFill: Color,
) {
    companion object {
        val Light = VicuGlassSurfaceSpec(
            tintColor = Color(0xFFFFFFFF).copy(alpha = 0.78f),
            backgroundColor = VicuColorTokens.LightGroupedSurface.copy(alpha = 0.88f),
            overlayScrim = Color(0xFFFDFDFF).copy(alpha = 0.56f),
            borderColor = Color(0x22000000),
            fallbackFill = VicuColorTokens.LightGroupedSurface.copy(alpha = 0.96f),
        )

        val Dark = VicuGlassSurfaceSpec(
            tintColor = Color(0xFF1C1C1E).copy(alpha = 0.58f),
            backgroundColor = VicuColorTokens.DarkGroupedSurface.copy(alpha = 0.86f),
            overlayScrim = Color(0xFF161618).copy(alpha = 0.34f),
            borderColor = Color(0x28FFFFFF),
            fallbackFill = VicuColorTokens.DarkGroupedSurface.copy(alpha = 0.92f),
        )

        fun forTheme(isDark: Boolean): VicuGlassSurfaceSpec = if (isDark) Dark else Light
    }
}

/**
 * Floating control-layer pill bar (single-layer Haze Glass on supported devices,
 * calm translucent fallback otherwise). Never nest glass inside this container.
 */
@Composable
fun VicuGlassPillBar(
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    glassEnabled: Boolean = rememberVicuGlassSupported(),
    shape: RoundedCornerShape = CircleShape,
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val colors = VicuTheme.colors
    val spec = VicuGlassSurfaceSpec.forTheme(isDark = colors.isDark)

    val containerModifier = if (glassEnabled) {
        val glassStyle = GlassStyle.regular.then {
            shape(shape)
            tint(spec.tintColor)
            backgroundColor(spec.backgroundColor)
        }
        modifier
            .clip(shape)
            .hazeGlass(
                input = HazeInput.Sources(state = hazeState),
                style = glassStyle,
                performanceMode = HazePerformanceMode.Balanced,
            )
            .background(spec.overlayScrim, shape)
            .border(0.75.dp, spec.borderColor, shape)
    } else {
        modifier
            .clip(shape)
            .background(spec.fallbackFill, shape)
            .border(0.75.dp, spec.borderColor, shape)
    }

    Row(
        modifier = containerModifier
            .heightIn(min = 56.dp)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * Lightweight edge-to-edge top status bar scrim (`pageBackground` fade-out) preventing scrolling
 * card text from overlapping system clock/battery icons in both Light and Dark themes.
 */
@Composable
fun VicuStatusBarScrim(
    modifier: Modifier = Modifier,
    baseColor: Color = VicuTheme.colors.pageBackground,
) {
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val scrimHeight = statusBarHeight + 20.dp
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(scrimHeight)
            .background(
                Brush.verticalGradient(
                    0.0f to baseColor.copy(alpha = 0.96f),
                    0.58f to baseColor.copy(alpha = 0.88f),
                    0.84f to baseColor.copy(alpha = 0.42f),
                    1.0f to Color.Transparent,
                ),
            ),
    )
}
