package com.ryanmorrisroe.lyriamp.ui.glyph

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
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
        drawRect(
            color = color,
            topLeft = Offset(3f * unit, 5f * unit),
            size = Size(18f * unit, 14f * unit),
            style = Stroke(width = 1.8f * unit)
        )
        drawLine(
            color,
            Offset(6f * unit, 9f * unit),
            Offset(12f * unit, 9f * unit),
            strokeWidth = 1.8f * unit,
            cap = StrokeCap.Round
        )
        drawCircle(
            color,
            radius = 2f * unit,
            center = Offset(17f * unit, 10f * unit),
            style = Stroke(width = 1.5f * unit)
        )
        drawCircle(color, radius = 1f * unit, center = Offset(17f * unit, 15f * unit))
        drawLine(
            color,
            Offset(7f * unit, 21f * unit),
            Offset(17f * unit, 21f * unit),
            strokeWidth = 1.8f * unit,
            cap = StrokeCap.Round
        )
    }
}
