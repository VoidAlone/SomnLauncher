package com.voidalone.somnlauncher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun AmbientPage() {
    val colors = LocalSomnAppearance.current.colors
    val clock by produceState(initialValue = formatTime()) {
        while (true) {
            value = formatTime()
            delay(30_000)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .padding(SomnSpacing.Spacious),
        contentAlignment = Alignment.TopStart
    ) {
        Column {
            Text(
                "SOMN",
                color = colors.mutedText,
                fontFamily = SomnTypographyRoles.Metadata.fontFamily,
                fontWeight = SomnTypographyRoles.ShellTitle.fontWeight,
                fontSize = SomnTypographyRoles.Metadata.fontSize
            )
            Spacer(Modifier.height(SomnSpacing.Small))
            Text(
                clock,
                color = colors.primaryText,
                fontFamily = SomnTypographyRoles.Clock.fontFamily,
                fontWeight = SomnTypographyRoles.Clock.fontWeight,
                fontSize = SomnTypographyRoles.Clock.fontSize
            )
            Text(
                SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(Date()),
                color = colors.mutedText,
                fontFamily = SomnTypographyRoles.MonospaceBody.fontFamily
            )
        }
    }
}

private fun formatTime(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
