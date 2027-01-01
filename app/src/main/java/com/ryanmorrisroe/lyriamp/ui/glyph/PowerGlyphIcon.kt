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
fun PowerGlyphIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        drawArc(
            color = color,
            startAngle = 315f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(3.5f * unit, 3.5f * unit),
            size = Size(17f * unit, 17f * unit),
            style = Stroke(width = 2f * unit, cap = StrokeCap.Round)
        )
        drawLine(
            color = color,
            start = Offset(12f * unit, 2f * unit),
            end = Offset(12f * unit, 11f * unit),
            strokeWidth = 2f * unit,
            cap = StrokeCap.Round
        )
    }
}
