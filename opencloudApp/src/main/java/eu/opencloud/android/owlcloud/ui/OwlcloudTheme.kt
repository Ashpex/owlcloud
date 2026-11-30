// SPDX-License-Identifier: GPL-2.0-only
package eu.opencloud.android.owlcloud.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Restrained surfaces and small radii shared by migrated screens. */
@Composable
fun OwlcloudTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFFA9C7FF), background = Color(0xFF11151C), surface = Color(0xFF191E27),
    ) else lightColorScheme(
        primary = Color(0xFF2856A0), background = Color(0xFFF6F7F9), surface = Color.White,
    )
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(2.dp), small = RoundedCornerShape(4.dp),
            medium = RoundedCornerShape(4.dp), large = RoundedCornerShape(6.dp),
            extraLarge = RoundedCornerShape(8.dp),
        ),
        content = content,
    )
}
