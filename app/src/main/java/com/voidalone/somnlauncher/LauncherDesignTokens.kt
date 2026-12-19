package com.voidalone.somnlauncher

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class SomnPalette(
    val canvas: Color,
    val panel: Color,
    val raisedPanel: Color,
    val accent: Color,
    val attention: Color,
    val mutedText: Color,
    val border: Color,
    val selection: Color,
    val primaryText: Color,
    val listText: Color,
    val error: Color,
    val enabledActionBorder: Color,
    val disabledActionBorder: Color,
    val compactActionBorder: Color = accent
) {
    val focusBorder: Color get() = accent
}

internal data class SomnAppearance(
    val colors: SomnPalette,
    val shellInset: Dp,
    val panelShape: Shape = RectangleShape,
    val itemShape: Shape = RectangleShape,
    val navigatorTabShape: Shape = RoundedCornerShape(8.dp),
    val softNavigator: Boolean = false,
    val resultsWallpaperAlpha: Float? = null,
    private val homeScrimAlpha: Float = 0.32f,
    private val appsScrimAlpha: Float = 0.72f
) {
    fun scrim(space: SpaceId): Color = when (space) {
        SpaceId.AMBIENT -> colors.canvas.copy(alpha = homeScrimAlpha)
        SpaceId.APPLICATIONS -> colors.canvas.copy(alpha = appsScrimAlpha)
        SpaceId.SETTINGS -> colors.canvas.copy(alpha = 0.90f)
    }

    fun panel(backdropRendered: Boolean, configuredAlpha: Float): Color =
        if (backdropRendered) colors.panel.copy(alpha = configuredAlpha) else colors.panel
}

private val TerminalAppearance = SomnAppearance(
    colors = SomnPalette(
        canvas = Color(0xFF091113),
        panel = Color(0xFF111C20),
        raisedPanel = Color(0xFF17262B),
        accent = Color(0xFF72F1C8),
        attention = Color(0xFFFFD166),
        mutedText = Color(0xFF91A5AA),
        border = Color(0xFF34474D),
        selection = Color(0xFF183A34),
        primaryText = Color.White,
        listText = Color(0xFFD6E0E2),
        error = Color(0xFFFF7B7B),
        enabledActionBorder = Color(0xFF466069),
        disabledActionBorder = Color(0xFF26353A)
    ),
    shellInset = 12.dp
)

private val SoftAppearance = SomnAppearance(
    colors = SomnPalette(
        canvas = Color(0xFF11151D),
        panel = Color(0xFF1B2230),
        raisedPanel = Color(0xFF252E3D),
        accent = Color(0xFFB8D4FF),
        attention = Color(0xFFF3D8A7),
        mutedText = Color(0xFFC2CDDB),
        border = Color(0xFF3A4657),
        selection = Color(0xFF364968),
        primaryText = Color(0xFFF4F7FC),
        listText = Color(0xFFE0E7F2),
        error = Color(0xFFFFA8AD),
        enabledActionBorder = Color(0xFF53657E),
        disabledActionBorder = Color(0xFF333F50),
        compactActionBorder = Color(0xFF53657E)
    ),
    shellInset = 4.dp,
    panelShape = RoundedCornerShape(12.dp),
    itemShape = RoundedCornerShape(7.dp),
    navigatorTabShape = RoundedCornerShape(9.dp),
    softNavigator = true,
    resultsWallpaperAlpha = 0.70f,
    homeScrimAlpha = 0.74f,
    appsScrimAlpha = 0.62f
)

internal fun LauncherTheme.appearance(
    cornerStyle: LauncherCornerStyle = LauncherCornerStyle.PRESET
): SomnAppearance {
    val preset = when (this) {
        LauncherTheme.TERMINAL -> TerminalAppearance
        LauncherTheme.SOFT -> SoftAppearance
    }
    return when (cornerStyle) {
        LauncherCornerStyle.PRESET -> preset
        LauncherCornerStyle.SQUARE -> preset.copy(
            panelShape = RectangleShape,
            itemShape = RectangleShape,
            navigatorTabShape = RectangleShape
        )
        LauncherCornerStyle.ROUNDED -> preset.copy(
            panelShape = SoftAppearance.panelShape,
            itemShape = SoftAppearance.itemShape,
            navigatorTabShape = SoftAppearance.navigatorTabShape
        )
    }
}

internal fun LauncherTheme.effectiveShellInset(outerGapDp: Int?): Dp =
    outerGapDp?.dp ?: appearance().shellInset

internal val LocalSomnAppearance = staticCompositionLocalOf { TerminalAppearance }

internal object SomnSpacing {
    val HairlineInset = 2.dp
    val Tight = 3.dp
    val Small = 4.dp
    val PaneGap = 4.dp
    val ActionVertical = 5.dp
    val Compact = 6.dp
    val Standard = 7.dp
    val Comfortable = 8.dp
    val Panel = 10.dp
    val Screen = 12.dp
    val Section = 14.dp
    val Spacious = 16.dp
    val Message = 20.dp
}

internal object SomnDensityTokens {
    val WideBreakpoint = 600.dp
    val CompactHeightBreakpoint = 500.dp
    val ChromeTouchTarget = 48.dp
    val CompactListRowVertical = SomnSpacing.Small
    val ListRowVertical = SomnSpacing.Standard
    val CompactListHeaderVertical = SomnSpacing.Tight
    val ListHeaderVertical = SomnSpacing.Compact
}

internal object SomnApplicationRowTokens {
    fun iconSize(compact: Boolean) = applicationRowGeometry(compact).iconSizeDp.dp
    fun minimumHeight(compact: Boolean) = applicationRowGeometry(compact).minimumHeightDp.dp
}

internal object SomnBorderTokens {
    val StandardWidth = 1.dp
    val NoWidth = 0.dp
}

internal data class SomnTypographyRole(
    val fontFamily: FontFamily? = null,
    val fontWeight: FontWeight? = null,
    val fontSize: TextUnit = TextUnit.Unspecified
)

internal object SomnTypographyRoles {
    private val monospace = FontFamily.Monospace

    val ShellTitle = SomnTypographyRole(
        fontFamily = monospace,
        fontWeight = FontWeight.Bold
    )
    val ShellStatus = SomnTypographyRole(
        fontFamily = monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp
    )
    val Navigation = SomnTypographyRole(
        fontFamily = monospace,
        fontSize = 11.sp
    )
    val Status = SomnTypographyRole(
        fontFamily = monospace,
        fontSize = 11.sp
    )
    val CommandHint = SomnTypographyRole(
        fontFamily = monospace,
        fontSize = 10.sp
    )
    val PanelTitle = ShellTitle
    val Clock = SomnTypographyRole(
        fontFamily = monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp
    )
    val MonospaceBody = SomnTypographyRole(fontFamily = monospace)
    val Metadata = SomnTypographyRole(
        fontFamily = monospace,
        fontSize = 11.sp
    )
    val SmallMetadata = SomnTypographyRole(
        fontFamily = monospace,
        fontSize = 10.sp
    )
    val TinyMetadata = SomnTypographyRole(
        fontFamily = monospace,
        fontSize = 9.sp
    )
    val ActionTitle = SomnTypographyRole(
        fontFamily = monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp
    )
    val Message = SomnTypographyRole(
        fontFamily = monospace,
        fontWeight = FontWeight.Bold
    )
}
