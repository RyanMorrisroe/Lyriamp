package com.ryanmorrisroe.lyriamp.ui.glyph

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke

@Composable
fun ReceiverGlyphIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        drawRoundRect(
            color = color,
            topLeft = Offset(1.5f * unit, 7f * unit),
            size = Size(21f * unit, 10f * unit),
            cornerRadius = CornerRadius(1.5f * unit, 1.5f * unit),
            style = Stroke(width = 1.8f * unit)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(4f * unit, 10f * unit),
            size = Size(8f * unit, 4f * unit),
            cornerRadius = CornerRadius(0.5f * unit, 0.5f * unit),
            style = Stroke(width = 1.3f * unit)
        )
        drawCircle(
            color = color,
            radius = 2.2f * unit,
            center = Offset(18.5f * unit, 12f * unit),
            style = Stroke(width = 1.5f * unit)
        )
        drawCircle(
            color = color,
            radius = 0.6f * unit,
            center = Offset(18.5f * unit, 12f * unit)
        )
        drawCircle(color, radius = 0.65f * unit, center = Offset(14f * unit, 12f * unit))
        drawCircle(color, radius = 0.65f * unit, center = Offset(15.8f * unit, 12f * unit))
    }
}
