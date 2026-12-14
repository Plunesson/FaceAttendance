package com.example.faceattendance.ui.camera

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** One face box to draw. [rect] is in analysis-bitmap pixel coordinates. */
data class OverlayBox(
    val rect: RectF,
    val color: Color,
    val label: String? = null,
    val thicknessDp: Float = 3f
)

/**
 * Compose Canvas drawn over a CameraX PreviewView (FILL_CENTER). Maps bitmap coordinates to view
 * coordinates, mirrors horizontally for the front camera, draws boxes with labels above them.
 */
@Composable
fun FaceOverlay(
    boxes: List<OverlayBox>,
    frameWidth: Int,
    frameHeight: Int,
    mirror: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = with(density) { 14.dp.toPx() }
            isFakeBoldText = true
        }
    }
    val bgPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (frameWidth <= 0 || frameHeight <= 0) return@Canvas
        val scale = max(size.width / frameWidth, size.height / frameHeight)
        val dx = (size.width - frameWidth * scale) / 2f
        val dy = (size.height - frameHeight * scale) / 2f

        for (box in boxes) {
            var l = box.rect.left * scale + dx
            var r = box.rect.right * scale + dx
            val t = box.rect.top * scale + dy
            val b = box.rect.bottom * scale + dy
            if (mirror) {
                val nl = size.width - r
                val nr = size.width - l
                l = nl
                r = nr
            }
            drawRect(
                color = box.color,
                topLeft = Offset(l, t),
                size = Size(r - l, b - t),
                style = Stroke(width = box.thicknessDp.dp.toPx())
            )
            box.label?.let { label ->
                val pad = 6.dp.toPx()
                val textW = textPaint.measureText(label)
                val textH = textPaint.textSize
                val bgTop = (t - textH - pad * 2).coerceAtLeast(0f)
                bgPaint.color = box.color.copy(alpha = 0.85f).toArgb()
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRect(l, bgTop, l + textW + pad * 2, bgTop + textH + pad * 2, bgPaint)
                    canvas.nativeCanvas.drawText(label, l + pad, bgTop + textH + pad * 0.6f, textPaint)
                }
            }
        }
    }
}
