package com.whitemagic.camera.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whitemagic.camera.camera.AppSettings
import com.whitemagic.camera.camera.CameraEngine
import com.whitemagic.camera.camera.CameraCapabilities
import com.whitemagic.camera.camera.CaptureMode
import com.whitemagic.camera.camera.EngineState
import com.whitemagic.camera.camera.FlashModeSetting
import com.whitemagic.camera.camera.GridMode
import com.whitemagic.camera.camera.GuideMode
import com.whitemagic.camera.camera.LensCapabilities
import com.whitemagic.camera.camera.LensFacing
import com.whitemagic.camera.camera.PhotoAspect
import com.whitemagic.camera.camera.SettingsStore
import com.whitemagic.camera.camera.Stabilization
import com.whitemagic.camera.camera.TimerDelay
import com.whitemagic.camera.camera.VideoResolution
import com.whitemagic.camera.camera.formatFocus
import com.whitemagic.camera.camera.formatShutter
import com.whitemagic.camera.lut.Lut3D
import com.whitemagic.camera.lut.LutRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/** Root gate: asks for CAMERA + RECORD_AUDIO once, then hosts the camera UI. */
@Composable
fun WhiteMagicRoot() {
    val context = LocalContext.current
    var hasCam by remember { mutableStateOf(hasPermission(context, Manifest.permission.CAMERA)) }
    var hasMic by remember { mutableStateOf(hasPermission(context, Manifest.permission.RECORD_AUDIO)) }
    var autoAsked by rememberSaveable { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasCam = hasPermission(context, Manifest.permission.CAMERA)
        hasMic = hasPermission(context, Manifest.permission.RECORD_AUDIO)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasCam = hasPermission(context, Manifest.permission.CAMERA)
        hasMic = hasPermission(context, Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(Unit) {
        if (!hasCam && !autoAsked) {
            autoAsked = true
            launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    if (!hasCam) {
        PermissionScreen(
            onRequest = { launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) },
            onOpenSettings = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                }
            },
        )
    } else {
        CameraScreen(
            hasMic = hasMic,
            onRequestPermissions = { launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) },
            onOpenAppSettings = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                }
            },
        )
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WmColors.Black)
            .padding(horizontal = 26.dp)
            .padding(top = 86.dp, bottom = 30.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "WHITE MAGIC",
                color = WmColors.White,
                fontFamily = WmFonts.Doto,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                letterSpacing = 1.5.sp,
            )
            Spacer(Modifier.width(8.dp))
            WmDot(WmColors.Red, 8.dp)
        }
        Spacer(Modifier.height(6.dp))
        WmLabel("PROFESSIONAL CAMERA · ${Build.MODEL}", color = WmColors.Gray, size = 9, spacing = 2.2f)
        Spacer(Modifier.height(44.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val shades = listOf(0.14f, 0.3f, 0.48f, 0.68f, 0.88f, 1f)
            shades.forEach { v ->
                Box(Modifier.size(12.dp).background(Color(v, v, v * 0.97f), RoundedCornerShape(2.dp)))
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(
            text = "CAMERA\nACCESS",
            color = WmColors.White,
            fontFamily = WmFonts.Doto,
            fontWeight = FontWeight.Bold,
            fontSize = 58.sp,
            lineHeight = 60.sp,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = "White Magic needs the camera to build a live viewfinder with manual exposure, focus, stabilization and LUT grading. Microphone access is optional and only used for the audio track of recorded video.",
            color = WmColors.White70,
            fontFamily = WmFonts.Grotesk,
            fontSize = 15.sp,
            lineHeight = 21.sp,
        )
        Spacer(Modifier.height(18.dp))
        WmNote("NO ACCOUNT · NO ADS · NO NETWORK · PHOTOS AND VIDEOS ARE SAVED TO PICTURES/WHITE MAGIC AND MOVIES/WHITE MAGIC ON THIS DEVICE.")
        Spacer(Modifier.weight(1f))
        WmButton("GRANT CAMERA + MICROPHONE", onClick = onRequest, modifier = Modifier.fillMaxWidth(), icon = WmIcon.Lock)
        Spacer(Modifier.height(10.dp))
        WmButton("OPEN APP SETTINGS", onClick = onOpenSettings, modifier = Modifier.fillMaxWidth(), primary = false, icon = WmIcon.External)
        Spacer(Modifier.height(14.dp))
        WmLabel(
            "IF THE PROMPT NO LONGER APPEARS, ANDROID HAS MUTED IT — ENABLE CAMERA IN APP SETTINGS.",
            color = WmColors.Dim, size = 8, spacing = 1f, align = TextAlign.Start,
        )
    }
}

@Composable
fun CameraScreen(
    hasMic: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val prefs = remember { SettingsStore(context) }
    var settings by remember { mutableStateOf(prefs.load()) }
    var luts by remember { mutableStateOf<List<Lut3D>>(emptyList()) }
    var lutError by remember { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf<WmSheet?>(null) }
    var showGallery by remember { mutableStateOf(false) }
    var rebindNonce by remember { mutableStateOf(0) }
    var focusVisible by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

    val repo = remember { LutRepository(context) }
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val engine = remember { CameraEngine(context, lifecycleOwner, previewView) }
    val state by engine.state.collectAsStateWithLifecycle()
    val histogram by engine.histogram.collectAsStateWithLifecycle()
    val caps = remember(settings.lens) { CameraCapabilities.read(context, settings.lens) }
    val selectedLut = remember(luts, settings.selectedLutId) { luts.firstOrNull { it.id == settings.selectedLutId } }
    val lutActive = settings.mode == CaptureMode.PHOTO && selectedLut != null && settings.lutEnabled && settings.lutIntensity > 0.001f

    val update: SettingsUpdate = { transform -> settings = transform(settings) }

    LaunchedEffect(settings) {
        withContext(Dispatchers.IO) { prefs.save(settings) }
    }
    LaunchedEffect(Unit) {
        val loaded = repo.list()
        luts = loaded
        val id = settings.selectedLutId
        if (id != null && loaded.none { it.id == id }) {
            settings = settings.copy(selectedLutId = null)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                lutError = null
                val name = queryDisplayName(context, uri)
                runCatching { repo.import(uri, name) }
                    .onSuccess { imported ->
                        luts = repo.list()
                        settings = settings.copy(
                            selectedLutId = imported.id,
                            lutEnabled = true,
                            lutIntensity = if (settings.lutIntensity < 0.05f) 1f else settings.lutIntensity,
                        )
                    }
                    .onFailure { lutError = it.message ?: it.javaClass.simpleName }
            }
        }
    }

    DisposableEffect(engine) {
        onDispose { engine.release() }
    }
    // Session-defining options rebuild the camera; everything else is applied live and debounced.
    LaunchedEffect(settings.rebindKey, rebindNonce) {
        engine.bind(settings, selectedLut)
    }
    LaunchedEffect(settings, selectedLut) {
        if (state.bound || state.binding) {
            delay(24)
            engine.applyDynamic(settings, selectedLut)
        }
    }
    LaunchedEffect(state.messageSeq) {
        val msg = state.message
        if (!msg.isNullOrBlank()) {
            toast = msg
            delay(2600)
            if (toast == msg) toast = null
        }
    }
    LaunchedEffect(state.focusRingSeq) {
        if (state.focusRing != null) {
            focusVisible = true
            delay(1200)
            focusVisible = false
        }
    }

    val captureAspect = if (settings.mode == CaptureMode.VIDEO || settings.photoAspect == PhotoAspect.RATIO_16_9) 16f / 9f else 4f / 3f
    val busy = state.captureBusy || state.binding

    Box(
        Modifier
            .fillMaxSize()
            .background(WmColors.Black),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = 36.dp, bottom = 18.dp),
        ) {
            TopHud(
                settings = settings,
                selectedLut = selectedLut,
                lutActive = lutActive,
                tabsEnabled = !state.recording && !busy,
                onMode = { mode -> if (!state.recording && !busy) settings = settings.copy(mode = mode) },
                onLut = { sheet = WmSheet.Lut },
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(captureAspect),
                    ) {
                        Viewfinder(
                            engine = engine,
                            previewView = previewView,
                            settings = settings,
                            state = state,
                            caps = caps,
                            histogram = histogram,
                            activeLut = selectedLut,
                            focusVisible = focusVisible,
                            captureAspect = captureAspect,
                            modifier = Modifier.fillMaxSize(),
                            onRetry = { rebindNonce++ },
                            onUse30Fps = if (settings.mode == CaptureMode.VIDEO && settings.videoFps != 30) {
                                { settings = settings.copy(videoFps = 30) }
                            } else null,
                        )
                        if (toast != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 10.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(WmColors.White)
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = toast.orEmpty(),
                                    color = WmColors.Black,
                                    fontFamily = WmFonts.Mono,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.5.sp,
                                    letterSpacing = 1.1.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    if (state.maxZoom > 1.05f || state.minZoom < 0.95f) {
                        Spacer(Modifier.height(10.dp))
                        ZoomRow(state = state, onZoom = { engine.setZoomRatio(it) })
                    }
                }
            }

            TelemetryBar(settings, state, caps)
            Spacer(Modifier.height(6.dp))
            QuickBar(
                settings = settings,
                state = state,
                caps = caps,
                selectedLut = selectedLut,
                hasMic = hasMic,
                onOpen = { sheet = it },
                onUpdate = update,
                onHistogram = { settings = settings.copy(histogram = !settings.histogram) },
                onRequestMic = onRequestPermissions,
            )
            Spacer(Modifier.height(8.dp))
            ProDeck(
                settings = settings,
                state = state,
                caps = caps,
                selectedLut = selectedLut,
                lutActive = lutActive,
                hasMic = hasMic,
                onOpen = { sheet = it },
                onRequestMic = onRequestPermissions,
                onUpdate = update,
            )
            Spacer(Modifier.height(4.dp))
            ShutterRow(
                settings = settings,
                state = state,
                busy = busy,
                onThumb = { if (state.lastThumbUri != null) showGallery = true },
                onShutter = {
                    if (settings.mode == CaptureMode.PHOTO) {
                        engine.capturePhoto(settings, selectedLut)
                    } else if (state.recording) {
                        engine.stopRecording()
                    } else {
                        engine.startRecording(settings)
                    }
                },
                onPause = { engine.toggleRecordingPause() },
                onFlip = {
                    if (!state.recording && !busy) {
                        settings = settings.copy(lens = if (settings.lens == LensFacing.BACK) LensFacing.FRONT else LensFacing.BACK)
                    }
                },
                flipEnabled = !state.recording && !state.binding && !state.captureBusy,
                onMenu = { sheet = WmSheet.Menu },
            )
        }

        WmSheetHost(
            sheet = sheet,
            settings = settings,
            state = state,
            caps = caps,
            luts = luts,
            activeLut = selectedLut,
            lutError = lutError,
            hasMic = hasMic,
            onDismiss = { sheet = null },
            onUpdate = update,
            onImportLut = {
                lutError = null
                runCatching { importLauncher.launch(arrayOf("*/*")) }
                    .onFailure { lutError = "No file picker is available on this device" }
            },
            onSelectLut = { lut ->
                lutError = null
                settings = settings.copy(
                    selectedLutId = lut.id,
                    lutEnabled = true,
                    lutIntensity = if (settings.lutIntensity < 0.05f) 1f else settings.lutIntensity,
                )
            },
            onDeleteLut = { lut ->
                scope.launch {
                    runCatching { repo.delete(lut.id) }
                    luts = repo.list()
                    if (settings.selectedLutId == lut.id) {
                        settings = settings.copy(selectedLutId = null)
                    }
                }
            },
            onRequestMic = onRequestPermissions,
            onOpenAppSettings = onOpenAppSettings,
            onReset = {
                settings = AppSettings()
                sheet = null
                lutError = null
            },
        )

        if (showGallery && state.lastThumbUri != null) {
            GalleryDialog(
                uri = state.lastThumbUri!!,
                isVideo = state.lastThumbIsVideo,
                onDismiss = { showGallery = false },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Top HUD + telemetry + zoom
// ---------------------------------------------------------------------------------------------

@Composable
private fun TopHud(
    settings: AppSettings,
    selectedLut: Lut3D?,
    lutActive: Boolean,
    tabsEnabled: Boolean,
    onMode: (CaptureMode) -> Unit,
    onLut: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "WHITE MAGIC",
                    color = WmColors.White,
                    fontFamily = WmFonts.Doto,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                )
                Spacer(Modifier.width(4.dp))
                WmDot(WmColors.Red, 4.dp)
            }
            Spacer(Modifier.height(2.dp))
            WmLabel("PRO CAMERA", color = WmColors.Gray, size = 7, spacing = 1.5f)
        }

        WmSegmented(
            options = listOf("PHOTO", "VIDEO"),
            selectedIndex = if (settings.mode == CaptureMode.PHOTO) 0 else 1,
            modifier = Modifier.width(136.dp),
            enabled = tabsEnabled,
        ) { index ->
            onMode(if (index == 0) CaptureMode.PHOTO else CaptureMode.VIDEO)
        }

        val active = lutActive
        val hasLook = selectedLut != null
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) WmColors.White10 else WmColors.Black)
                    .border(1.dp, if (active) WmColors.White else WmColors.Line, RoundedCornerShape(10.dp))
                    .clickable(onClick = onLut)
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (active || !hasLook) {
                    WmDot(if (active) WmColors.Red else WmColors.Dim, 4.dp)
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = "LUT",
                    color = if (active) WmColors.White else WmColors.Gray,
                    fontFamily = WmFonts.Mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                )
            }
        }
    }
}

@Composable
private fun TelemetryBar(settings: AppSettings, state: EngineState, caps: LensCapabilities?) {
    val pro = settings.pro
    val iso = if (pro.isoManual) pro.iso else state.liveIso
    val shutter = formatShutter(if (pro.shutterManual) pro.shutterNs else state.liveShutterNs)
    val evText = String.format(Locale.US, "%+.1f EV", pro.evIndex / 6f)
    val focus = if (pro.focusManual) "MF ${formatFocus(pro.focusDiopters)}" else "AF-C"
    val wb = if (pro.wbManual && settings.mode == CaptureMode.PHOTO) "${pro.wbKelvin}K" else "AWB"
    val zoom = String.format(Locale.US, "%.1f×", state.zoomRatio)
    val anyManual = pro.isoManual || pro.shutterManual || pro.focusManual || (pro.wbManual && settings.mode == CaptureMode.PHOTO)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (anyManual) {
                WmDot(WmColors.Red, 4.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = if (pro.exposureManual) "ISO $iso · $shutter" else "ISO $iso · $shutter · $evText",
                color = WmColors.White70,
                fontFamily = WmFonts.Mono,
                fontSize = 9.sp,
                letterSpacing = 0.5.sp,
                maxLines = 1,
            )
        }
        Text(
            text = "$focus · $wb · $zoom",
            color = WmColors.White45,
            fontFamily = WmFonts.Mono,
            fontSize = 9.sp,
            letterSpacing = 0.5.sp,
            maxLines = 1,
        )
    }
}

private fun zoomPresets(minZoom: Float, maxZoom: Float): List<Float> {
    val list = mutableListOf<Float>()
    if (minZoom < 0.95f) list.add(((minZoom * 10f).roundToInt() / 10f).coerceAtLeast(0.1f))
    if (minZoom <= 1.02f && maxZoom >= 1f) list.add(1f)
    listOf(2f, 5f, 10f).forEach { if (it <= maxZoom + 0.05f) list.add(it) }
    val roundedMax = (maxZoom * 10f).roundToInt() / 10f
    if (roundedMax >= 1f && (list.isEmpty() || roundedMax > list.last() + 0.05f)) list.add(roundedMax)
    if (list.isEmpty()) list.add(1f.coerceIn(minZoom, maxZoom.coerceAtLeast(minZoom)))
    return list.distinct().sorted()
}

private fun zoomLabel(z: Float): String =
    if (abs(z - z.roundToInt()) < 0.04f) "${z.roundToInt()}×" else String.format(Locale.US, "%.1f×", z)

@Composable
private fun ZoomRow(state: EngineState, onZoom: (Float) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val presets = zoomPresets(state.minZoom.coerceAtLeast(0.1f), state.maxZoom.coerceAtLeast(1f))
        presets.forEachIndexed { index, preset ->
            if (index > 0) Spacer(Modifier.width(7.dp))
            val active = abs(state.zoomRatio - preset) / preset < 0.06f
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(if (active) WmColors.White else WmColors.Black.copy(alpha = 0.82f))
                    .border(1.dp, if (active) WmColors.White else WmColors.Line, RoundedCornerShape(100.dp))
                    .clickable { onZoom(preset) }
                    .padding(horizontal = 13.dp, vertical = 6.dp),
            ) {
                Text(
                    text = zoomLabel(preset),
                    color = if (active) WmColors.Black else WmColors.White70,
                    fontFamily = WmFonts.Mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.5.sp,
                )
            }
        }
        Spacer(Modifier.width(9.dp))
        WmLabel("ZOOM", color = WmColors.Dim, size = 7, spacing = 1.5f)
    }
}

// ---------------------------------------------------------------------------------------------
// Quick chips + pro deck
// ---------------------------------------------------------------------------------------------

private fun stabShort(s: Stabilization): String = when (s) {
    Stabilization.OFF -> "OFF"
    Stabilization.OIS -> "OIS"
    Stabilization.ACTION -> "OIS+EIS"
}

private fun resShort(r: VideoResolution): String = when (r) {
    VideoResolution.HD -> "720P"
    VideoResolution.FHD -> "1080P"
    VideoResolution.UHD -> "4K"
}

private fun gridShort(g: GridMode): String = when (g) {
    GridMode.OFF -> "OFF"
    GridMode.THIRDS -> "3×3"
    GridMode.CENTER -> "CROSS"
    GridMode.GOLDEN -> "PHI"
}

private fun guideShort(g: GuideMode): String = if (g == GuideMode.NONE) "OFF" else g.label

private fun timerShort(t: TimerDelay): String = if (t.seconds == 0) "OFF" else "${t.seconds}S"

@Composable
private fun QuickBar(
    settings: AppSettings,
    state: EngineState,
    caps: LensCapabilities?,
    selectedLut: Lut3D?,
    hasMic: Boolean,
    onOpen: (WmSheet) -> Unit,
    onUpdate: SettingsUpdate,
    onHistogram: () -> Unit,
    onRequestMic: () -> Unit,
) {
    val locked = state.recording || state.binding || state.captureBusy
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (settings.mode == CaptureMode.PHOTO) {
            WmChip("STAB", stabShort(settings.stabilization), settings.stabilization != Stabilization.OFF, onClick = { onOpen(WmSheet.Stab) })
            WmChip(
                "COLOR · LUT",
                if (settings.lutEnabled && selectedLut != null) "ON · ${selectedLut.title.uppercase(Locale.US).take(9)}" else if (selectedLut != null) "OFF" else "NONE",
                settings.lutEnabled && selectedLut != null,
                accent = settings.lutEnabled && selectedLut != null,
                onClick = { onOpen(WmSheet.Lut) },
            )
            WmChip("GRID", gridShort(settings.grid), settings.grid != GridMode.OFF, onClick = { onOpen(WmSheet.Grid) })
            WmChip("GUIDE", guideShort(settings.guide), settings.guide != GuideMode.NONE, onClick = { onOpen(WmSheet.Guide) })
            WmChip("TIMER", timerShort(settings.timer), settings.timer != TimerDelay.OFF, onClick = { onOpen(WmSheet.Timer) })
            WmChip(
                "FLASH",
                settings.flash.label,
                settings.flash != FlashModeSetting.OFF,
                accent = settings.flash == FlashModeSetting.ON,
                enabled = caps?.hasFlash == true,
                onClick = { onOpen(WmSheet.Flash) },
            )
            WmChip("FRAME", if (settings.photoAspect == PhotoAspect.RATIO_4_3) "4:3" else "16:9", settings.photoAspect != PhotoAspect.RATIO_4_3, onClick = { onOpen(WmSheet.Aspect) })
            WmChip("HISTOGRAM", if (settings.histogram) "LUMA" else "OFF", settings.histogram, onClick = onHistogram)
        } else {
            WmChip("FORMAT", resShort(settings.videoResolution), settings.videoResolution != VideoResolution.UHD, onClick = { onOpen(WmSheet.Resolution) })
            WmChip("FPS", settings.videoFps.toString(), settings.videoFps != 30, onClick = { onOpen(WmSheet.Fps) })
            WmChip("BITRATE", if (settings.videoBitrateMbps == 0) "AUTO" else "${settings.videoBitrateMbps}M", settings.videoBitrateMbps != 0, onClick = { onOpen(WmSheet.Bitrate) })
            WmChip("STAB", stabShort(settings.stabilization), settings.stabilization != Stabilization.OFF, onClick = { onOpen(WmSheet.Stab) })
            WmChip(
                "AUDIO",
                if (!hasMic) "MIC OFF" else if (settings.audioEnabled) "ON" else "OFF",
                settings.audioEnabled && hasMic,
                onClick = { if (!hasMic) onRequestMic() else onUpdate { it.copy(audioEnabled = !it.audioEnabled) } },
            )
            WmChip(
                "TORCH",
                if (settings.flash == FlashModeSetting.ON) "ON" else "OFF",
                settings.flash == FlashModeSetting.ON,
                accent = settings.flash == FlashModeSetting.ON,
                enabled = caps?.hasFlash == true,
                onClick = { onUpdate { it.copy(flash = if (it.flash == FlashModeSetting.ON) FlashModeSetting.OFF else FlashModeSetting.ON) } },
            )
            WmChip("GRID", gridShort(settings.grid), settings.grid != GridMode.OFF, onClick = { onOpen(WmSheet.Grid) })
            WmChip("GUIDE", guideShort(settings.guide), settings.guide != GuideMode.NONE, onClick = { onOpen(WmSheet.Guide) })
            WmChip("HISTOGRAM", if (settings.histogram) "LUMA" else "OFF", settings.histogram, onClick = onHistogram)
            // Keep the reference so the bar rebuilds palette when the locked state changes.
            if (locked) Spacer(Modifier.width(1.dp))
        }
    }
}

@Composable
private fun ProDeck(
    settings: AppSettings,
    state: EngineState,
    caps: LensCapabilities?,
    selectedLut: Lut3D?,
    lutActive: Boolean,
    hasMic: Boolean,
    onOpen: (WmSheet) -> Unit,
    onRequestMic: () -> Unit,
    onUpdate: SettingsUpdate,
) {
    val pro = settings.pro
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WmTile(
            label = "ISO",
            value = (if (pro.isoManual) pro.iso else state.liveIso).toString(),
            active = pro.isoManual,
            accent = pro.isoManual,
            badge = if (pro.isoManual) "MANUAL" else "AUTO · LIVE",
            onClick = { onOpen(WmSheet.Iso) },
        )
        WmTile(
            label = "SHUTTER",
            value = formatShutter(if (pro.shutterManual) pro.shutterNs else state.liveShutterNs),
            active = pro.shutterManual,
            accent = pro.shutterManual,
            badge = if (pro.shutterManual) "MANUAL" else "AUTO · LIVE",
            onClick = { onOpen(WmSheet.Shutter) },
        )
        val evText = if (pro.evIndex == 0) "0.0" else String.format(Locale.US, "%+.1f", pro.evIndex / 6f)
        WmTile(
            label = "EV",
            value = "$evText EV",
            active = pro.evIndex != 0 && !pro.exposureManual,
            accent = pro.evIndex != 0 && !pro.exposureManual,
            badge = if (pro.exposureManual) "LOCKED · MANUAL" else "AUTO",
            onClick = { onOpen(WmSheet.Ev) },
        )
        WmTile(
            label = "FOCUS",
            value = if (pro.focusManual) formatFocus(pro.focusDiopters) else "AF-C",
            active = pro.focusManual,
            accent = pro.focusManual,
            badge = if (pro.focusManual) "MANUAL" else "CONTINUOUS",
            onClick = { onOpen(WmSheet.Focus) },
        )
        if (settings.mode == CaptureMode.PHOTO) {
            WmTile(
                label = "WB",
                value = if (pro.wbManual) "${pro.wbKelvin}K" else "AWB",
                active = pro.wbManual,
                accent = pro.wbManual,
                badge = if (pro.wbManual) "MANUAL · DIGITAL" else "HARDWARE 3A",
                onClick = { onOpen(WmSheet.Wb) },
            )
        }
        WmTile(
            label = "STAB",
            value = stabShort(settings.stabilization),
            active = settings.stabilization != Stabilization.OFF,
            badge = if (settings.stabilization == Stabilization.ACTION && settings.mode == CaptureMode.VIDEO) "OIS + EIS ARMED" else "STABILIZATION",
            onClick = { onOpen(WmSheet.Stab) },
        )
        if (settings.mode == CaptureMode.PHOTO) {
            WmTile(
                label = "LUT",
                value = when {
                    selectedLut == null -> "NONE"
                    !settings.lutEnabled -> "OFF"
                    else -> selectedLut.title.uppercase(Locale.US).take(8)
                },
                active = lutActive,
                accent = lutActive,
                badge = if (selectedLut == null) "IMPORT .CUBE" else "PHOTO · BAKED",
                onClick = { onOpen(WmSheet.Lut) },
            )
        } else {
            WmTile(
                label = "FORMAT",
                value = resShort(settings.videoResolution),
                active = settings.videoResolution != VideoResolution.UHD,
                badge = "RESOLUTION",
                onClick = { onOpen(WmSheet.Resolution) },
            )
            WmTile(
                label = "FPS",
                value = settings.videoFps.toString(),
                active = settings.videoFps != 30,
                badge = "FRAME RATE",
                onClick = { onOpen(WmSheet.Fps) },
            )
            WmTile(
                label = "BITRATE",
                value = if (settings.videoBitrateMbps == 0) "AUTO" else "${settings.videoBitrateMbps}M",
                active = settings.videoBitrateMbps != 0,
                badge = "ENCODER",
                onClick = { onOpen(WmSheet.Bitrate) },
            )
            WmTile(
                label = "AUDIO",
                value = if (settings.audioEnabled && hasMic) "ON" else "OFF",
                active = settings.audioEnabled && hasMic,
                badge = if (hasMic) "MIC TRACK" else "MIC NOT GRANTED",
                onClick = { if (!hasMic) onRequestMic() else onUpdate { it.copy(audioEnabled = !it.audioEnabled) } },
            )
            WmTile(
                label = "TORCH",
                value = if (settings.flash == FlashModeSetting.ON) "ON" else "OFF",
                active = settings.flash == FlashModeSetting.ON,
                accent = settings.flash == FlashModeSetting.ON,
                enabled = caps?.hasFlash == true,
                badge = "CONTINUOUS LED",
                onClick = { onUpdate { it.copy(flash = if (it.flash == FlashModeSetting.ON) FlashModeSetting.OFF else FlashModeSetting.ON) } },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shutter row
// ---------------------------------------------------------------------------------------------

@Composable
private fun ThumbButton(uri: Uri?, isVideo: Boolean, onClick: () -> Unit, size: Dp = 52.dp) {
    val context = LocalContext.current
    val thumb by produceState<ImageBitmap?>(initialValue = null, uri) {
        value = if (uri == null) null else withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(180, 180), null) }
                .getOrNull()?.asImageBitmap()
        }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(WmColors.Surface2)
            .border(1.dp, WmColors.Line, CircleShape)
            .clickable(enabled = uri != null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "Last capture",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            WmIconView(WmIcon.Photo, Modifier.size(20.dp), if (uri == null) WmColors.Dim else WmColors.White70)
        }
        if (uri != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp)
                    .size(16.dp)
                    .background(WmColors.Black, CircleShape)
                    .border(1.dp, WmColors.White45, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (isVideo) {
                    WmIconView(WmIcon.Play, Modifier.size(8.dp), WmColors.White)
                } else {
                    WmDot(WmColors.Red, 5.dp)
                }
            }
        }
    }
}

@Composable
private fun ShutterButton(
    mode: CaptureMode,
    state: EngineState,
    enabled: Boolean,
    onPhoto: () -> Unit,
    onVideo: () -> Unit,
) {
    val counting = state.countdown != null
    val recording = state.recording
    val clickable = when {
        mode == CaptureMode.PHOTO -> enabled || counting
        else -> enabled && !state.binding && state.bound || recording
    }
    Box(
        modifier = Modifier
            .size(84.dp)
            .clip(CircleShape)
            .clickable(enabled = clickable) {
                if (mode == CaptureMode.PHOTO) onPhoto() else onVideo()
            },
        contentAlignment = Alignment.Center,
    ) {
        // outer ring
        Box(
            modifier = Modifier
                .size(80.dp)
                .border(
                    width = 3.dp,
                    color = when {
                        !clickable -> WmColors.White20
                        mode == CaptureMode.VIDEO && recording -> WmColors.Red
                        else -> WmColors.White
                    },
                    shape = CircleShape,
                ),
        )
        when {
            mode == CaptureMode.PHOTO && counting -> {
                // cancel affordance while the self timer runs
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .background(WmColors.Red, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(18.dp)
                            .background(WmColors.White, RoundedCornerShape(3.dp)),
                    )
                }
            }
            mode == CaptureMode.PHOTO -> {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .alpha(if (state.captureBusy) 0.38f else 1f)
                        .background(if (state.bound) WmColors.White else WmColors.White20, CircleShape),
                )
            }
            recording -> {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(if (state.recordingPaused) WmColors.White70 else WmColors.White, RoundedCornerShape(7.dp)),
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .alpha(if (state.bound) 1f else 0.35f)
                        .background(WmColors.Red, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun ShutterRow(
    settings: AppSettings,
    state: EngineState,
    busy: Boolean,
    onThumb: () -> Unit,
    onShutter: () -> Unit,
    onPause: () -> Unit,
    onFlip: () -> Unit,
    flipEnabled: Boolean,
    onMenu: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ThumbButton(uri = state.lastThumbUri, isVideo = state.lastThumbIsVideo, onClick = onThumb)
        if (settings.mode == CaptureMode.VIDEO && state.recording) {
            WmRoundIconButton(
                icon = if (state.recordingPaused) WmIcon.Play else WmIcon.Pause,
                onClick = onPause,
                size = 46.dp,
                iconSize = 19.dp,
                tint = if (state.recordingPaused) WmColors.White else WmColors.Red,
            )
        } else {
            Spacer(Modifier.size(46.dp))
        }
        ShutterButton(
            mode = settings.mode,
            state = state,
            enabled = state.bound && !busy,
            onPhoto = onShutter,
            onVideo = onShutter,
        )
        WmRoundIconButton(
            icon = WmIcon.Flip,
            onClick = onFlip,
            size = 46.dp,
            iconSize = 21.dp,
            enabled = flipEnabled,
        )
        WmRoundIconButton(
            icon = WmIcon.Sliders,
            onClick = onMenu,
            size = 46.dp,
            iconSize = 20.dp,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Gallery preview dialog
// ---------------------------------------------------------------------------------------------

@Composable
private fun GalleryDialog(uri: Uri, isVideo: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val mime = if (isVideo) "video/mp4" else "image/jpeg"
    val bitmap by produceState<ImageBitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(1600, 1600), null) }
                .getOrNull()?.asImageBitmap()
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(WmColors.Black)
                .padding(horizontal = 16.dp)
                .padding(top = 30.dp, bottom = 22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    WmLabel("LAST CAPTURE", color = WmColors.Dim, size = 8, spacing = 2f)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (isVideo) "VIDEO" else "PHOTO",
                        color = WmColors.White,
                        fontFamily = WmFonts.Doto,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        letterSpacing = 0.8.sp,
                    )
                }
                WmRoundIconButton(WmIcon.Close, onDismiss, size = 38.dp, iconSize = 15.dp)
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(WmColors.Surface)
                    .border(1.dp, WmColors.LineSoft, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = if (isVideo) "Video preview" else "Photo preview",
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = WmColors.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(12.dp))
                        WmLabel("LOADING PREVIEW", color = WmColors.Gray, size = 8, spacing = 1.8f)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                WmButton(
                    text = "OPEN",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(uri, mime)
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    icon = WmIcon.External,
                )
                Spacer(Modifier.width(10.dp))
                WmButton(
                    text = "SHARE",
                    onClick = {
                        runCatching {
                            val send = Intent(Intent.ACTION_SEND)
                                .setType(mime)
                                .putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            context.startActivity(Intent.createChooser(send, "Share ${if (isVideo) "video" else "photo"}"))
                        }
                    },
                    modifier = Modifier.weight(1f),
                    primary = false,
                )
            }
            Spacer(Modifier.height(8.dp))
            WmLabel(
                "SAVED IN ${if (isVideo) "MOVIES" else "PICTURES"}/WHITE MAGIC · TAP OPEN FOR THE ORIGINAL FILE",
                color = WmColors.Dim, size = 8, spacing = 1f,
            )
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()
