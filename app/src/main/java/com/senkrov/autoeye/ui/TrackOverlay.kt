package com.senkrov.autoeye.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.senkrov.autoeye.AutoEyeViewModel
import kotlin.math.min

@Composable
fun TrackOverlay(
    boxes: List<AutoEyeViewModel.Box>,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFF9FE870)
) {
    Canvas(modifier) {
        val stroke = Stroke(width = 3f * density, cap = StrokeCap.Square)
        for (box in boxes) {
            val left = box.left * size.width
            val top = box.top * size.height
            val right = box.right * size.width
            val bottom = box.bottom * size.height
            val arm = min(right - left, bottom - top) * 0.22f
            if (arm <= 1f) continue
            corner(left, top, arm, arm, stroke, color)
            corner(right, top, -arm, arm, stroke, color)
            corner(left, bottom, arm, -arm, stroke, color)
            corner(right, bottom, -arm, -arm, stroke, color)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.corner(
    x: Float,
    y: Float,
    dx: Float,
    dy: Float,
    stroke: Stroke,
    color: Color
) {
    drawLine(color, Offset(x, y), Offset(x + dx, y), stroke.width, stroke.cap)
    drawLine(color, Offset(x, y), Offset(x, y + dy), stroke.width, stroke.cap)
}
