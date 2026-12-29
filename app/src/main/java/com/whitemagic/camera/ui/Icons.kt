package com.whitemagic.camera.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.min

enum class WmIcon {
    Sliders, Flip, Close, Pause, Play, Plus, Trash, Photo, ChevronLeft, ChevronRight, Check, Import, External, Lock, Grip
}

/** Hand-drawn technical line glyphs so the icon set stays consistent with the dot-matrix identity. */
@Composable
fun WmIconView(icon: WmIcon, modifier: Modifier = Modifier, tint: Color = WmColors.White) {
    Canvas(modifier) {
        val s = min(size.width, size.height) / 24f
        val ox = (size.width - 24f * s) / 2f
        val oy = (size.height - 24f * s) / 2f
        val stroke = Stroke(width = 1.9f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)

        fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 1.9f, color: Color = tint) =
            drawLine(color, p(x1, y1), p(x2, y2), strokeWidth = width * s, cap = StrokeCap.Round)

        fun path(build: Path.() -> Unit, fill: Boolean = false) {
            val path = Path().apply(build)
            drawContext.canvas.save()
            drawContext.canvas.translate(ox, oy)
            drawContext.canvas.scale(s, s)
            drawPath(path, tint, style = if (fill) androidx.compose.ui.graphics.drawscope.Fill else stroke)
            drawContext.canvas.restore()
        }

        when (icon) {
            WmIcon.Sliders -> {
                line(3f, 6f, 21f, 6f)
                drawCircle(tint, 2.4f * s, p(8f, 6f))
                line(3f, 12f, 21f, 12f)
                drawCircle(tint, 2.4f * s, p(16f, 12f))
                line(3f, 18f, 21f, 18f)
                drawCircle(tint, 2.4f * s, p(10f, 18f))
            }
            WmIcon.Flip -> {
                drawArc(
                    tint, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                    topLeft = p(4f, 4f), size = Size(16f * s, 16f * s), style = stroke,
                )
                line(17.2f, 3.6f, 17.6f, 8.4f)
                line(17.2f, 3.6f, 12.6f, 5.2f)
                drawArc(
                    tint, startAngle = 20f, sweepAngle = 140f, useCenter = false,
                    topLeft = p(4f, 4f), size = Size(16f * s, 16f * s), style = stroke,
                )
                line(6.8f, 20.4f, 6.4f, 15.6f)
                line(6.8f, 20.4f, 11.4f, 18.8f)
            }
            WmIcon.Close -> {
                line(6f, 6f, 18f, 18f)
                line(18f, 6f, 6f, 18f)
            }
            WmIcon.Pause -> {
                line(8.5f, 6f, 8.5f, 18f, 2.8f)
                line(15.5f, 6f, 15.5f, 18f, 2.8f)
            }
            WmIcon.Play -> path({
                moveTo(8f, 5f)
                lineTo(19f, 12f)
                lineTo(8f, 19f)
                close()
            }, fill = true)
            WmIcon.Plus -> {
                line(12f, 4.5f, 12f, 19.5f)
                line(4.5f, 12f, 19.5f, 12f)
            }
            WmIcon.Trash -> {
                line(4.5f, 7f, 19.5f, 7f)
                line(9.5f, 7f, 10.2f, 4.6f)
                line(14.5f, 7f, 13.8f, 4.6f)
                line(10.2f, 4.6f, 13.8f, 4.6f)
                path({
                    moveTo(6.6f, 7.4f)
                    lineTo(7.6f, 19.4f)
                    lineTo(16.4f, 19.4f)
                    lineTo(17.4f, 7.4f)
                })
                line(10.3f, 10.6f, 10.6f, 16f)
                line(13.7f, 10.6f, 13.4f, 16f)
            }
            WmIcon.Photo -> {
                drawRoundRect(
                    tint, topLeft = p(3.5f, 5f), size = Size(17f * s, 14f * s),
                    cornerRadius = CornerRadius(2f * s, 2f * s), style = stroke,
                )
                drawCircle(tint, 1.7f * s, p(8.6f, 9.8f), style = Stroke(1.6f * s))
                path({
                    moveTo(4.8f, 17.2f)
                    lineTo(10.2f, 12.6f)
                    lineTo(13.2f, 15.2f)
                    lineTo(15.4f, 13.2f)
                    lineTo(19.4f, 16.8f)
                })
            }
            WmIcon.ChevronLeft -> {
                line(14.5f, 5.5f, 8f, 12f)
                line(8f, 12f, 14.5f, 18.5f)
            }
            WmIcon.ChevronRight -> {
                line(9.5f, 5.5f, 16f, 12f)
                line(16f, 12f, 9.5f, 18.5f)
            }
            WmIcon.Check -> {
                line(5f, 12.6f, 10f, 17.4f)
                line(10f, 17.4f, 19f, 6.8f)
            }
            WmIcon.Import -> {
                line(12f, 4f, 12f, 15f)
                line(7.6f, 10.8f, 12f, 15.2f)
                line(16.4f, 10.8f, 12f, 15.2f)
                path({
                    moveTo(4.5f, 15.5f)
                    lineTo(4.5f, 19.5f)
                    lineTo(19.5f, 19.5f)
                    lineTo(19.5f, 15.5f)
                })
            }
            WmIcon.External -> {
                path({
                    moveTo(13.5f, 5f)
                    lineTo(5f, 5f)
                    lineTo(5f, 19f)
                    lineTo(19f, 19f)
                    lineTo(19f, 10.5f)
                })
                line(11f, 13f, 19.5f, 4.5f)
                line(14f, 4.5f, 19.5f, 4.5f)
                line(19.5f, 4.5f, 19.5f, 10f)
            }
            WmIcon.Lock -> {
                drawRoundRect(
                    tint, topLeft = p(5.5f, 10.5f), size = Size(13f * s, 9.5f * s),
                    cornerRadius = CornerRadius(2f * s, 2f * s), style = stroke,
                )
                drawArc(
                    tint, startAngle = 180f, sweepAngle = 180f, useCenter = false,
                    topLeft = p(8f, 4.2f), size = Size(8f * s, 10f * s), style = stroke,
                )
                drawCircle(tint, 1.4f * s, p(12f, 15.2f))
            }
            WmIcon.Grip -> {
                line(7f, 8.5f, 17f, 8.5f, 2.2f)
                line(7f, 15.5f, 17f, 15.5f, 2.2f)
            }
        }
    }
}
