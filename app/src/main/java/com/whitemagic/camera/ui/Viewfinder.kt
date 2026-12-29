package com.whitemagic.camera.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.LifecycleOwner
import androidx.camera.view.PreviewView
import com.whitemagic.camera.R
import com.whitemagic.camera.camera.AppSettings
import com.whitemagic.camera.camera.CameraEngine
import com.whitemagic.camera.camera.CaptureMode
import com.whitemagic.camera.camera.EngineState
import com.whitemagic.camera.camera.GridMode
import com.whitemagic.camera.camera.GuideMode
import com.whitemagic.camera.camera.HistogramData
import com.whitemagic.camera.camera.LensCapabilities
import com.whitemagic.camera.camera.ProSettings
import com.whitemagic.camera.lut.Lut3D
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.roundToInt

/** Low-pass accelerometer roll in degrees (0 = perfectly upright portrait). */
@Composable
fun rememberRollDegrees(active: Boolean): State<Float> {
    val context = LocalContext.current
    val angle: MutableFloatState = remember { mutableFloatStateOf(0f) }
    DisposableEffect(active) {
        if (!active) {
            angle.floatValue = 0f
            return@DisposableEffect onDispose { }
        }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (manager == null || sensor == null) {
            return@DisposableEffect onDispose { }
        }
        var gx = 0f
        var gy = 9.8f
        var seeded = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                if (!seeded) {
                    gx = x
                    gy = y
                    seeded = true
                } else {
                    gx += (x - gx) * 0.18f
                    gy += (y - gy) * 0.18f
                }
                angle.floatValue = Math.toDegrees(atan2(gx.toDouble(), gy.toDouble())).toFloat()
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }
    return angle
}

@Composable
fun Viewfinder(
    engine: CameraEngine,
    previewView: PreviewView,
    settings: AppSettings,
    state: EngineState,
    caps: LensCapabilities?,
    histogram: HistogramData,
    activeLut: Lut3D?,
    focusVisible: Boolean,
    captureAspect: Float,
    onRetry: () -> Unit,
    onUse30Fps: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val currentSettings by rememberUpdatedState(settings)
    val roll by rememberRollDegrees(settings.level && state.bound)
    val context = LocalContext.current
    val guideTypeface: Typeface? = remember(context) {
        runCatching { ResourcesCompat.getFont(context, R.font.space_mono_bold) }.getOrNull()
    }
    val guideTextPaint: Paint = remember(guideTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(242, 243, 243, 239)
            typeface = guideTypeface
        }
    }

    Box(modifier.background(WmColors.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Tap to focus / meter and pinch to zoom.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(engine) {
                    detectTapGestures { offset ->
                        engine.tapToFocus(offset.x, offset.y, currentSettings)
                    }
                }
                .pointerInput(engine) {
                    detectTransformGestures { _, _, zoom, _ ->
                        if (zoom != 1f) engine.zoomByPinch(zoom)
                    }
                }
        )

        // Grid + aspect guide + corner brackets.
        Canvas(Modifier.fillMaxSize()) {
            drawGrid(settings.grid)
            drawGuide(settings.guide, captureAspect, guideTextPaint)
            drawCornerBrackets()
        }

        if (settings.level && state.bound) {
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val half = 58.dp.toPx()
                val gap = 9.dp.toPx()
                val level = abs(roll) < 1.5f
                val color = if (level) WmColors.White else WmColors.White45
                rotate(degrees = -roll, pivot = Offset(cx, cy)) {
                    drawLine(color, Offset(cx - half, cy), Offset(cx - gap, cy), 1.6.dp.toPx(), StrokeCap.Round)
                    drawLine(color, Offset(cx + gap, cy), Offset(cx + half, cy), 1.6.dp.toPx(), StrokeCap.Round)
                    val tick = 4.dp.toPx()
                    drawLine(color, Offset(cx - half, cy - tick), Offset(cx - half, cy + tick), 1.6.dp.toPx(), StrokeCap.Round)
                    drawLine(color, Offset(cx + half, cy - tick), Offset(cx + half, cy + tick), 1.6.dp.toPx(), StrokeCap.Round)
                }
                drawCircle(if (level) WmColors.Red else color, 2.2.dp.toPx(), Offset(cx, cy))
                if (level) {
                    // small centre dot turns red only when the horizon is locked
                }
            }
        }

        FocusRing(state.focusRing, focusVisible)

        // Top-left status: recording timer or processing spinner.
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (state.recording) {
                RecordingBadge(state.recordingPaused, state.recordingMs)
            }
            if (state.captureBusy) {
                PulsingBadge(text = if (state.countdown != null) "TIMER ARMED" else "PROCESSING")
            }
        }

        // Top-right lens identity + manual flag.
        if (caps != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val manual = settings.pro.exposureManual || settings.pro.focusManual || settings.pro.wbManual
                HudBadge {
                    if (manual) {
                        WmDot(WmColors.Red, 4.dp)
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = "${caps.equivalentMm.roundToInt()}MM · ${caps.apertureLabel}",
                        color = WmColors.White,
                        fontFamily = WmFonts.Mono,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        letterSpacing = 0.8.sp,
                    )
                }
            }
        }

        // Bottom-left live histogram.
        if (settings.histogram) {
            HistogramView(
                data = histogram,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp),
            )
        }

        // Bottom-right grade status.
        val gradeNote = buildList {
            if (settings.pro.wbManual && settings.mode == CaptureMode.PHOTO) {
                add("WB ${settings.pro.wbKelvin}K")
            }
            if (activeLut != null && settings.lutEnabled && settings.lutIntensity > 0.001f && settings.mode == CaptureMode.PHOTO) {
                add("LUT ${activeLut.title.uppercase(Locale.US).take(14)}")
            }
        }
        if (gradeNote.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                gradeNote.forEach { note ->
                    HudBadge {
                        WmDot(WmColors.Red, 4.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = note,
                            color = WmColors.White,
                            fontFamily = WmFonts.Mono,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.5.sp,
                            letterSpacing = 0.7.sp,
                        )
                    }
                }
            }
        }

        if (state.countdown != null) {
            CountdownOverlay(state.countdown)
        }

        // Camera not ready / error panel.
        if (state.binding) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(WmColors.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    DotMatrixLoader()
                    Spacer(Modifier.height(14.dp))
                    WmLabel("STARTING CAMERA", color = WmColors.White70, size = 10, spacing = 2.4f)
                }
            }
        } else if (state.error != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(WmColors.Black.copy(alpha = 0.9f))
                    .padding(22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    WmDot(WmColors.Red, 8.dp)
                    Spacer(Modifier.height(12.dp))
                    WmLabel("CAMERA OFFLINE", color = WmColors.Red, size = 10, bold = true, spacing = 2.2f)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = state.error,
                        color = WmColors.White,
                        fontFamily = WmFonts.Grotesk,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WmButton("RETRY", onClick = onRetry, modifier = Modifier.width(118.dp), icon = WmIcon.Flip)
                        if (settings.mode == CaptureMode.VIDEO && onUse30Fps != null) {
                            WmButton(
                                "USE 30 FPS",
                                onClick = onUse30Fps,
                                modifier = Modifier.width(150.dp),
                                primary = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Tiny animated dot-matrix loading mark. */
@Composable
private fun DotMatrixLoader() {
    val transition = rememberInfiniteTransition(label = "loader")
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = 9f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Restart), label = "phase",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for (i in 0 until 3) {
            val bright = ((phase.toInt() % 3) == i)
            WmDot(if (bright) WmColors.White else WmColors.Dim, if (bright) 7.dp else 5.dp)
        }
    }
}

@Composable
private fun HudBadge(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(WmColors.Black.copy(alpha = 0.68f))
            .border(1.dp, WmColors.LineSoft, RoundedCornerShape(7.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun PulsingBadge(text: String) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 1f, targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "alpha",
    )
    HudBadge {
        Box(Modifier.alpha(alpha)) { WmDot(WmColors.Red, 5.dp) }
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            color = WmColors.White,
            fontFamily = WmFonts.Mono,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            letterSpacing = 1.1.sp,
        )
    }
}

@Composable
private fun RecordingBadge(paused: Boolean, ms: Long) {
    val transition = rememberInfiniteTransition(label = "rec")
    val alpha by transition.animateFloat(
        initialValue = 1f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "recAlpha",
    )
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val time = String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60)
    HudBadge {
        if (paused) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(WmColors.White, RoundedCornerShape(1.dp)),
            )
        } else {
            Box(Modifier.alpha(alpha)) { WmDot(WmColors.Red, 6.dp) }
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = if (paused) "PAUSED  $time" else "REC  $time",
            color = WmColors.White,
            fontFamily = WmFonts.Mono,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.1.sp,
        )
    }
}

@Composable
private fun FocusRing(focus: Pair<Float, Float>?, visible: Boolean) {
    val alpha by animateFloatAsState(
        targetValue = if (visible && focus != null) 1f else 0f,
        animationSpec = tween(180), label = "focusAlpha",
    )
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 1.3f,
        animationSpec = tween(220), label = "focusScale",
    )
    if (focus != null && alpha > 0.01f) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = focus.first.coerceIn(0f, size.width)
            val cy = focus.second.coerceIn(0f, size.height)
            val radius = 30.dp.toPx() * scale
            val stroke = 1.6.dp.toPx()
            drawCircle(WmColors.White, radius, Offset(cx, cy), alpha = alpha, style = Stroke(stroke))
            // focus tick marks on the ring
            val tick = 6.dp.toPx()
            val off = 4.dp.toPx()
            for (i in 0 until 4) {
                val horizontal = i < 2
                val dir = if (i % 2 == 0) -1f else 1f
                if (horizontal) {
                    drawLine(
                        WmColors.White,
                        Offset(cx + dir * (radius + off), cy),
                        Offset(cx + dir * (radius + off + tick), cy),
                        stroke, StrokeCap.Round, alpha = alpha,
                    )
                } else {
                    drawLine(
                        WmColors.White,
                        Offset(cx, cy + dir * (radius + off)),
                        Offset(cx, cy + dir * (radius + off + tick)),
                        stroke, StrokeCap.Round, alpha = alpha,
                    )
                }
            }
            drawCircle(WmColors.Red, 1.8.dp.toPx(), Offset(cx, cy), alpha = alpha)
        }
    }
}

@Composable
private fun CountdownOverlay(seconds: Int) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WmColors.Black.copy(alpha = 0.62f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            WmLabel("SELF TIMER", color = WmColors.White70, size = 10, bold = true, spacing = 3f)
            Spacer(Modifier.height(6.dp))
            Text(
                text = seconds.toString().padStart(2, '0'),
                color = WmColors.White,
                fontFamily = WmFonts.Doto,
                fontWeight = FontWeight.Bold,
                fontSize = 112.sp,
                lineHeight = 118.sp,
                letterSpacing = 3.sp,
            )
            Spacer(Modifier.height(4.dp))
            WmLabel("TAP SHUTTER TO CANCEL", color = WmColors.White45, size = 8.5f.toInt(), spacing = 1.8f)
        }
    }
}

/** Compact luminance histogram rendered from the ImageAnalysis Y plane. */
@Composable
fun HistogramView(data: HistogramData, modifier: Modifier = Modifier) {
    val bars = data.bins
    val peak = max(bars.maxOrNull() ?: 0f, 0.0001f)
    Column(
        modifier = modifier
            .width(138.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(WmColors.Black.copy(alpha = 0.72f))
            .border(1.dp, WmColors.LineSoft, RoundedCornerShape(9.dp))
            .padding(horizontal = 7.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "LUMA",
                color = WmColors.White70,
                fontFamily = WmFonts.Mono,
                fontWeight = FontWeight.Bold,
                fontSize = 7.5.sp,
                letterSpacing = 1.2.sp,
            )
            Text(
                text = "${(data.meanLuma * 100f).roundToInt()}%  CLIP ${(data.clippingHigh * 100f).roundToInt()}/${(data.clippingLow * 100f).roundToInt()}",
                color = WmColors.Gray,
                fontFamily = WmFonts.Mono,
                fontSize = 7.sp,
                letterSpacing = 0.4.sp,
            )
        }
        Spacer(Modifier.height(4.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(32.dp),
        ) {
            val n = bars.size
            val w = size.width / n
            // baseline
            drawLine(WmColors.White20, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
            for (i in 0 until n) {
                val h = (bars[i] / peak).coerceIn(0f, 1f) * (size.height - 2f)
                if (h > 0.3f) {
                    drawRect(
                        color = if (i < 2 || i > n - 3) WmColors.White else WmColors.White70,
                        topLeft = Offset(i * w + w * 0.12f, size.height - h),
                        size = Size(w * 0.76f, h),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Canvas helpers
// ---------------------------------------------------------------------------------------------

private fun DrawScope.drawGrid(mode: GridMode) {
    val line = WmColors.White.copy(alpha = 0.38f)
    val stroke = 1.dp.toPx()
    when (mode) {
        GridMode.OFF -> Unit
        GridMode.THIRDS -> {
            for (i in 1..2) {
                val x = size.width * i / 3f
                val y = size.height * i / 3f
                drawLine(line, Offset(x, 0f), Offset(x, size.height), stroke)
                drawLine(line, Offset(0f, y), Offset(size.width, y), stroke)
            }
        }
        GridMode.GOLDEN -> {
            for (f in floatArrayOf(0.382f, 0.618f)) {
                val x = size.width * f
                val y = size.height * f
                drawLine(line, Offset(x, 0f), Offset(x, size.height), stroke)
                drawLine(line, Offset(0f, y), Offset(size.width, y), stroke)
            }
        }
        GridMode.CENTER -> {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val arm = 26.dp.toPx()
            val gap = 7.dp.toPx()
            drawLine(line, Offset(cx - arm, cy), Offset(cx - gap, cy), stroke)
            drawLine(line, Offset(cx + gap, cy), Offset(cx + arm, cy), stroke)
            drawLine(line, Offset(cx, cy - arm), Offset(cx, cy - gap), stroke)
            drawLine(line, Offset(cx, cy + gap), Offset(cx, cy + arm), stroke)
            drawCircle(WmColors.White.copy(alpha = 0.7f), 2.dp.toPx(), Offset(cx, cy))
        }
    }
}

/** Target aspect ratio mask. Files always keep the full capture frame. */
fun guideFrame(size: Size, captureAspect: Float, guideRatio: Float?): Rect {
    if (guideRatio == null) return Rect(0f, 0f, size.width, size.height)
    return if (guideRatio >= captureAspect) {
        val fw = size.width
        val fh = fw / guideRatio
        Rect(0f, (size.height - fh) / 2f, fw, (size.height + fh) / 2f)
    } else {
        val fh = size.height
        val fw = fh * guideRatio
        Rect((size.width - fw) / 2f, 0f, (size.width + fw) / 2f, fh)
    }
}

private fun DrawScope.drawGuide(guide: GuideMode, captureAspect: Float, paint: Paint) {
    val ratio = guide.ratio ?: return
    val matte = WmColors.Black.copy(alpha = 0.62f)
    val frame = guideFrame(size, captureAspect, ratio)
    // matte outside the frame
    drawRect(matte, Offset(0f, 0f), Size(size.width, frame.top))
    drawRect(matte, Offset(0f, frame.bottom), Size(size.width, size.height - frame.bottom))
    drawRect(matte, Offset(0f, frame.top), Size(frame.left, frame.height))
    drawRect(matte, Offset(frame.right, frame.top), Size(size.width - frame.right, frame.height))
    // frame outline
    drawRect(
        color = WmColors.White.copy(alpha = 0.92f),
        topLeft = Offset(frame.left, frame.top),
        size = Size(frame.width, frame.height),
        style = Stroke(width = 1.4.dp.toPx()),
    )
    // small corner ticks
    val tick = 9.dp.toPx()
    val color = WmColors.White
    val w = 2.dp.toPx()
    listOf(
        Offset(frame.left, frame.top) to Offset(1f, 1f),
        Offset(frame.right, frame.top) to Offset(-1f, 1f),
        Offset(frame.left, frame.bottom) to Offset(1f, -1f),
        Offset(frame.right, frame.bottom) to Offset(-1f, -1f),
    ).forEach { (corner, dir) ->
        drawLine(color, corner, Offset(corner.x + dir.x * tick, corner.y), w, StrokeCap.Round)
        drawLine(color, corner, Offset(corner.x, corner.y + dir.y * tick), w, StrokeCap.Round)
    }
    // label using the monospace typeface
    paint.textSize = 9.sp.toPx()
    val label = "${guide.label}  ·  MASK"
    val textW = paint.measureText(label)
    val tx = (frame.left + 8.dp.toPx()).coerceAtMost(frame.right - textW - 8.dp.toPx()).coerceAtLeast(8.dp.toPx())
    val ty = (frame.top + 18.dp.toPx()).coerceAtMost(frame.bottom - 8.dp.toPx())
    drawContext.canvas.nativeCanvas.drawText(label, tx, ty, paint)
}

private fun DrawScope.drawCornerBrackets() {
    val inset = 9.dp.toPx()
    val len = 15.dp.toPx()
    val color = WmColors.White.copy(alpha = 0.8f)
    val stroke = 1.7.dp.toPx()
    val w = size.width
    val h = size.height
    // top-left
    drawLine(color, Offset(inset, inset), Offset(inset + len, inset), stroke, StrokeCap.Round)
    drawLine(color, Offset(inset, inset), Offset(inset, inset + len), stroke, StrokeCap.Round)
    // top-right
    drawLine(color, Offset(w - inset, inset), Offset(w - inset - len, inset), stroke, StrokeCap.Round)
    drawLine(color, Offset(w - inset, inset), Offset(w - inset, inset + len), stroke, StrokeCap.Round)
    // bottom-left
    drawLine(color, Offset(inset, h - inset), Offset(inset + len, h - inset), stroke, StrokeCap.Round)
    drawLine(color, Offset(inset, h - inset), Offset(inset, h - inset - len), stroke, StrokeCap.Round)
    // bottom-right
    drawLine(color, Offset(w - inset, h - inset), Offset(w - inset - len, h - inset), stroke, StrokeCap.Round)
    drawLine(color, Offset(w - inset, h - inset), Offset(w - inset, h - inset - len), stroke, StrokeCap.Round)
}
