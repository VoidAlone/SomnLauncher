package com.voidalone.somnlauncher

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object SomnColors {
    val Canvas = Color(0xFF091113)
    val Panel = Color(0xFF111C20)
    val RaisedPanel = Color(0xFF17262B)
    val Accent = Color(0xFF72F1C8)
    val Attention = Color(0xFFFFD166)
    val MutedText = Color(0xFF91A5AA)
    val Border = Color(0xFF34474D)
    val Selection = Color(0xFF183A34)
    val PrimaryText = Color.White
    val ListText = Color(0xFFD6E0E2)
    val Error = Color(0xFFFF7B7B)
    val EnabledActionBorder = Color(0xFF466069)
    val DisabledActionBorder = Color(0xFF26353A)
}

internal object SomnBackdropTokens {
    val OpaqueFallback = SomnColors.Canvas
    private val AmbientScrim = SomnColors.Canvas.copy(alpha = 0.32f)
    private val ApplicationsScrim = SomnColors.Canvas.copy(alpha = 0.72f)
    private val SettingsScrim = SomnColors.Canvas.copy(alpha = 0.90f)

    fun scrim(space: SpaceId): Color = when (space) {
        SpaceId.AMBIENT -> AmbientScrim
        SpaceId.APPLICATIONS -> ApplicationsScrim
        SpaceId.SETTINGS -> SettingsScrim
    }

    fun panel(backdropRendered: Boolean, configuredAlpha: Float): Color =
        if (backdropRendered) SomnColors.Panel.copy(alpha = configuredAlpha) else SomnColors.Panel
}

internal object SomnSelectionTokens {
    val Background = SomnColors.Selection
    val Border = SomnColors.Accent
    val Indicator = SomnColors.Accent
    val SelectedIndex = SomnColors.Attention
    val FocusedStatus = SomnColors.Attention
    val ReadyStatus = SomnColors.MutedText
}

internal object SomnSpacing {
    val HairlineInset = 2.dp
    val Tight = 3.dp
    val Small = 4.dp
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
