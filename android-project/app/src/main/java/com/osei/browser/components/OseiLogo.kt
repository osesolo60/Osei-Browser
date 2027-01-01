package com.osei.browser.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Original geometric compass-aperture mark for Osei Browser.
 */
@Composable
fun OseiLogo(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    incognito: Boolean = false
) {
    val bgColor = if (incognito) Color(0xFF334155) else Color(0xFF1A56DB)
    val accentLight = if (incognito) Color(0xFFCBD5E1) else Color(0xFF93C5FD)

    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        drawCircle(color = bgColor, radius = radius, center = center)
        drawCircle(
            color = Color.White,
            radius = radius * 0.56f,
            center = center,
            style = Stroke(width = radius * 0.14f)
        )

        val north = Path().apply {
            moveTo(center.x, center.y - radius * 0.36f)
            lineTo(center.x + radius * 0.18f, center.y)
            lineTo(center.x, center.y)
            close()
        }
        val south = Path().apply {
            moveTo(center.x, center.y + radius * 0.36f)
            lineTo(center.x - radius * 0.18f, center.y)
            lineTo(center.x, center.y)
            close()
        }
        val diamond = Path().apply {
            moveTo(center.x, center.y - radius * 0.36f)
            lineTo(center.x + radius * 0.18f, center.y)
            lineTo(center.x, center.y + radius * 0.36f)
            lineTo(center.x - radius * 0.18f, center.y)
            close()
        }
        drawPath(path = diamond, color = accentLight)
        drawPath(path = north, color = Color.White)
        drawPath(path = south, color = Color(0xFFDBEAFE))
    }
}
