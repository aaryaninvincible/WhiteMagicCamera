package com.whitemagic.camera.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.whitemagic.camera.lut.Lut3D
import com.whitemagic.camera.lut.LutBaker
import com.whitemagic.camera.lut.WhiteBalanceMath
import com.whitemagic.camera.lut.buildAgslShader
import com.whitemagic.camera.lut.identityLut
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class HistogramData(
    val bins: FloatArray = FloatArray(64),
    val meanLuma: Float = 0f,
    val clippingLow: Float = 0f,
    val clippingHigh: Float = 0f,
)

data class EngineState(
    val binding: Boolean = false,
    val bound: Boolean = false,
    val error: String? = null,
    val liveIso: Int = 100,
    val liveShutterNs: Long = 16_666_667L,
    val autoIso: Int = 100,
    val autoShutterNs: Long = 16_666_667L,
    val zoomRatio: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val recording: Boolean = false,
    val recordingPaused: Boolean = false,
    val recordingMs: Long = 0L,
    val lastThumbUri: Uri? = null,
    val lastThumbIsVideo: Boolean = false,
    val captureBusy: Boolean = false,
    val countdown: Int? = null,
    val message: String? = null,
    val messageSeq: Long = 0L,
    val focusRing: Pair<Float, Float>? = null,
    val focusRingSeq: Long = 0L,
)

/**
 * CameraX session controller. A single long-lived instance is owned by the camera screen.
 * Camera2Interop is used for manual sensor controls, stabilization and 3A feedback.
 */
class CameraEngine(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    val previewView: PreviewView,
) {
    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "wmc-capture") }
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "wmc-analysis") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _histogram = MutableStateFlow(HistogramData())
    val histogram: StateFlow<HistogramData> = _histogram.asStateFlow()

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var camera2Control: Camera2CameraControl? = null
    private var preview: Preview? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var analysis: ImageAnalysis? = null
    private var caps: LensCapabilities? = null
    private var activeRecording: Recording? = null
    private var timerJob: Job? = null
    private var countdownJob: Job? = null
    private var bindGeneration = 0
    private var torchOn = false

    @Volatile
    private var currentSettings: AppSettings = AppSettings()
    private var currentLut: Lut3D? = null

    // AGSL preview grade state.
    private var runtimeShader: RuntimeShader? = null
    private var previewLutBitmap: Bitmap? = null
    private var boundLutKey: String? = null
    private var appliedGradeKey: String? = null

    private var lastResultUiAt = 0L
    private var lastHistogramAt = 0L
    private var lastRotation = Surface.ROTATION_0

    // ---------------------------------------------------------------------------------------------
    // Binding
    // ---------------------------------------------------------------------------------------------

    suspend fun bind(settings: AppSettings, lut: Lut3D?) {
        val generation = ++bindGeneration
        currentSettings = settings
        currentLut = lut
        _state.update {
            it.copy(binding = true, error = null, bound = false, recording = false, recordingPaused = false, recordingMs = 0L)
        }
        if (activeRecording != null) {
            runCatching { activeRecording?.stop() }
            activeRecording = null
        }
        timerJob?.cancel()
        try {
            val cameraProvider = awaitProvider()
            if (generation != bindGeneration) return
            val capabilities = CameraCapabilities.read(context, settings.lens)
                ?: throw IllegalStateException("No ${settings.lens.name.lowercase()} camera was found on this device")
            val selector = buildSelector(capabilities)
            val rotation = currentDisplayRotation()
            lastRotation = rotation

            // Attach the 3A feedback callback before the preview use case is built.
            val captureCallback = object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult,
                ) {
                    onCaptureResult(result)
                }
            }
            val previewBuilder = Preview.Builder()
                .setTargetAspectRatio(previewAspect(settings))
                .setTargetRotation(rotation)
            Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(captureCallback)
            val previewUseCase = previewBuilder.build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val useCases = ArrayList<UseCase>()
            useCases.add(previewUseCase)

            var newImageCapture: ImageCapture? = null
            var newVideoCapture: VideoCapture<Recorder>? = null
            if (settings.mode == CaptureMode.PHOTO) {
                val builder = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setJpegQuality(95)
                    .setTargetAspectRatio(
                        if (settings.photoAspect == PhotoAspect.RATIO_4_3) AspectRatio.RATIO_4_3 else AspectRatio.RATIO_16_9
                    )
                    .setTargetRotation(rotation)
                    .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                newImageCapture = builder.build()
                useCases.add(newImageCapture)
            } else {
                val quality = when (settings.videoResolution) {
                    VideoResolution.HD -> Quality.HD
                    VideoResolution.FHD -> Quality.FHD
                    VideoResolution.UHD -> Quality.UHD
                }
                val qualitySelector = QualitySelector.from(
                    quality,
                    FallbackStrategy.lowerQualityOrHigherThan(quality)
                )
                val recorderBuilder = Recorder.Builder()
                    .setQualitySelector(qualitySelector)
                    .setExecutor(ioExecutor)
                if (settings.videoBitrateMbps > 0) {
                    recorderBuilder.setTargetVideoEncodingBitRate(settings.videoBitrateMbps * 1_000_000)
                }
                val recorder = recorderBuilder.build()
                val videoBuilder = VideoCapture.Builder(recorder)
                    .setTargetRotation(rotation)
                if (settings.videoFps != 30) {
                    videoBuilder.setTargetFrameRate(Range(settings.videoFps, settings.videoFps))
                }
                newVideoCapture = videoBuilder.build()
                useCases.add(newVideoCapture)
            }

            var newAnalysis: ImageAnalysis? = null
            if (settings.histogram) {
                newAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .setTargetRotation(rotation)
                    .build()
                    .also { it.setAnalyzer(analysisExecutor, ::analyzeFrame) }
                useCases.add(newAnalysis)
            }

            provider = cameraProvider
            cameraProvider.unbindAll()
            if (generation != bindGeneration) return
            val boundCamera = cameraProvider.bindToLifecycle(lifecycleOwner, selector, *useCases.toTypedArray())
            if (generation != bindGeneration) return

            camera = boundCamera
            caps = capabilities
            preview = previewUseCase
            imageCapture = newImageCapture
            videoCapture = newVideoCapture
            analysis = newAnalysis
            camera2Control = Camera2CameraControl.from(boundCamera.cameraControl)
            torchOn = false

            boundCamera.cameraInfo.zoomState.observe(lifecycleOwner) { zoom ->
                _state.update {
                    it.copy(
                        zoomRatio = zoom.zoomRatio,
                        minZoom = zoom.minZoomRatio,
                        maxZoom = zoom.maxZoomRatio,
                    )
                }
            }

            _state.update {
                it.copy(
                    binding = false,
                    bound = true,
                    error = null,
                    liveIso = capabilities.isoMin.coerceAtLeast(100),
                    liveShutterNs = 16_666_667L.coerceIn(capabilities.exposureMinNs, capabilities.exposureMaxNs),
                    autoIso = capabilities.isoMin.coerceAtLeast(100),
                    autoShutterNs = 16_666_667L.coerceIn(capabilities.exposureMinNs, capabilities.exposureMaxNs),
                    zoomRatio = boundCamera.cameraInfo.zoomState.value?.zoomRatio ?: 1f,
                    minZoom = boundCamera.cameraInfo.zoomState.value?.minZoomRatio ?: capabilities.minZoom,
                    maxZoom = boundCamera.cameraInfo.zoomState.value?.maxZoomRatio ?: capabilities.maxZoom,
                )
            }
            appliedGradeKey = null
            applyToCamera(currentSettings, currentLut)
        } catch (t: Throwable) {
            Log.e(TAG, "Camera bind failed", t)
            if (generation == bindGeneration) {
                _state.update {
                    it.copy(
                        binding = false,
                        bound = false,
                        error = bindError(t, settings),
                    )
                }
            }
        }
    }

    private suspend fun awaitProvider(): ProcessCameraProvider = suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                cont.resume(future.get())
            } catch (t: Throwable) {
                cont.resumeWithException(t)
            }
        }, mainExecutor)
    }

    private fun buildSelector(capabilities: LensCapabilities): CameraSelector {
        val wantedId = capabilities.cameraId
        val facingInt = if (capabilities.facing == LensFacing.BACK) {
            CameraSelector.LENS_FACING_BACK
        } else {
            CameraSelector.LENS_FACING_FRONT
        }
        return CameraSelector.Builder()
            .addCameraFilter { infos ->
                val byId = infos.filter { info ->
                    runCatching { Camera2CameraInfo.from(info).cameraId == wantedId }.getOrDefault(false)
                }
                byId.ifEmpty { infos.filter { it.lensFacing == facingInt } }
            }
            .build()
    }

    private fun previewAspect(settings: AppSettings): Int =
        if (settings.mode == CaptureMode.VIDEO || settings.photoAspect == PhotoAspect.RATIO_16_9) {
            AspectRatio.RATIO_16_9
        } else {
            AspectRatio.RATIO_4_3
        }

    private fun currentDisplayRotation(): Int {
        return try {
            context.display?.rotation ?: Surface.ROTATION_0
        } catch (_: Throwable) {
            Surface.ROTATION_0
        }
    }

    /** Keeps photo/video orientation correct when the device is rotated while the activity stays alive. */
    fun updateDisplayRotation() {
        val rotation = currentDisplayRotation()
        if (rotation == lastRotation) return
        lastRotation = rotation
        preview?.targetRotation = rotation
        imageCapture?.targetRotation = rotation
        videoCapture?.targetRotation = rotation
        analysis?.targetRotation = rotation
    }

    private fun bindError(t: Throwable, settings: AppSettings): String {
        val detail = t.message?.lineSequence()?.firstOrNull()?.take(140)
        return when {
            t is IllegalArgumentException && settings.mode == CaptureMode.VIDEO ->
                "This video format could not be started (${settings.videoResolution.label} · ${settings.videoFps} fps). Try 30 fps or a lower resolution."
            detail != null -> "Camera failed to start: $detail"
            else -> "Camera failed to start (${t.javaClass.simpleName})"
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Dynamic controls
    // ---------------------------------------------------------------------------------------------

    fun applyDynamic(settings: AppSettings, lut: Lut3D?) {
        currentSettings = settings
        currentLut = lut
        val snapshot = _state.value
        if (!snapshot.bound || snapshot.binding) return
        applyToCamera(settings, lut)
    }

    private fun applyToCamera(settings: AppSettings, lut: Lut3D?) {
        val boundCamera = camera ?: return
        val control = camera2Control ?: return
        val capabilities = caps

        val options = CaptureRequestOptions.Builder()
        val pro = settings.pro
        if (capabilities != null && capabilities.supportsManualSensor) {
            if (pro.exposureManual) {
                val state = _state.value
                val iso = (if (pro.isoManual) pro.iso else state.autoIso)
                    .coerceIn(capabilities.isoMin, capabilities.isoMax)
                val exposure = (if (pro.shutterManual) pro.shutterNs else state.autoShutterNs)
                    .coerceIn(capabilities.exposureMinNs, capabilities.exposureMaxNs)
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                options.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
                options.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposure)
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, 0)
            } else {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, pro.evIndex)
            }
        }
        if (capabilities != null && capabilities.focusMaxDiopters > 0f) {
            if (pro.focusManual) {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                options.setCaptureRequestOption(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    pro.focusDiopters.coerceIn(0f, capabilities.focusMaxDiopters),
                )
            } else {
                options.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                )
            }
        }
        if (capabilities != null) {
            val oisOn = settings.stabilization != Stabilization.OFF && capabilities.hasOis
            if (capabilities.hasOis) {
                options.setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    if (oisOn) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                    else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF,
                )
            }
            if (capabilities.hasEis) {
                val eisOn = settings.mode == CaptureMode.VIDEO &&
                    settings.stabilization == Stabilization.ACTION && capabilities.hasEis
                options.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    if (eisOn) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                    else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF,
                )
            }
        }
        val optionsFuture = control.setCaptureRequestOptions(options.build())
        optionsFuture.addListener({
            runCatching { optionsFuture.get() }.onFailure { Log.w(TAG, "Capture request options rejected: ${it.message}") }
        }, mainExecutor)

        // Photo flash / video torch.
        val hasFlash = capabilities?.hasFlash == true
        if (settings.mode == CaptureMode.PHOTO) {
            imageCapture?.flashMode = if (!hasFlash) {
                ImageCapture.FLASH_MODE_OFF
            } else {
                when (settings.flash) {
                    FlashModeSetting.OFF -> ImageCapture.FLASH_MODE_OFF
                    FlashModeSetting.AUTO -> ImageCapture.FLASH_MODE_AUTO
                    FlashModeSetting.ON -> ImageCapture.FLASH_MODE_ON
                }
            }
            if (torchOn) {
                torchOn = false
                boundCamera.cameraControl.enableTorch(false)
            }
        } else {
            val wantTorch = hasFlash && settings.flash == FlashModeSetting.ON
            if (wantTorch != torchOn) {
                torchOn = wantTorch
                val torchFuture = boundCamera.cameraControl.enableTorch(wantTorch)
                torchFuture.addListener({
                    runCatching { torchFuture.get() }
                }, mainExecutor)
            }
        }

        applyPreviewGrade(settings, lut)
    }

    /**
     * LUT grading and digital white balance are limited to photo mode. Photo output is baked on
     * the CPU so the saved JPEG matches the viewfinder; video uses the device's native color.
     */
    private fun isLutActive(lut: Lut3D?, settings: AppSettings): Boolean =
        settings.mode == CaptureMode.PHOTO && lut != null && settings.lutEnabled && settings.lutIntensity > 0.001f

    private fun wbActive(settings: AppSettings): Boolean = settings.mode == CaptureMode.PHOTO && settings.pro.wbManual

    // ---------------------------------------------------------------------------------------------
    // Live preview color pipeline (AGSL via RenderEffect, API 33+)
    // ---------------------------------------------------------------------------------------------

    private fun applyPreviewGrade(settings: AppSettings, lut: Lut3D?) {
        if (Build.VERSION.SDK_INT < 33) return
        val useLut = isLutActive(lut, settings)
        val useWb = wbActive(settings)
        if (!useLut && !useWb) {
            if (appliedGradeKey != "off") {
                previewView.setRenderEffect(null)
                appliedGradeKey = "off"
            }
            return
        }
        val gradeKey = listOf(
            if (useLut) lut?.id else "none",
            if (useLut) settings.lutIntensity else 0f,
            if (useWb) settings.pro.wbKelvin else 6500,
            if (useWb) settings.pro.wbTint else 0,
        ).joinToString("|")
        if (gradeKey == appliedGradeKey) return

        try {
            val shader = runtimeShader ?: RuntimeShader(buildAgslShader()).also { runtimeShader = it }
            val lutKey = if (useLut) lut!!.id else "identity"
            if (boundLutKey != lutKey) {
                val strip = (if (useLut) lut!! else identityLut()).buildStripBitmap()
                previewLutBitmap?.recycle()
                previewLutBitmap = strip
                val lutShader = BitmapShader(strip, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                shader.setInputBuffer("lut", lutShader)
                boundLutKey = lutKey
            }
            val activeLut = if (useLut) lut!! else identityLut()
            shader.setFloatUniform("lutEnabled", if (useLut) 1f else 0f)
            shader.setFloatUniform("lutSize", activeLut.size.toFloat())
            shader.setFloatUniform("intensity", settings.lutIntensity.coerceIn(0f, 1f))
            shader.setFloatUniform("dMinR", activeLut.domainMin[0])
            shader.setFloatUniform("dMinG", activeLut.domainMin[1])
            shader.setFloatUniform("dMinB", activeLut.domainMin[2])
            shader.setFloatUniform("invR", 1f / (activeLut.domainMax[0] - activeLut.domainMin[0]))
            shader.setFloatUniform("invG", 1f / (activeLut.domainMax[1] - activeLut.domainMin[1]))
            shader.setFloatUniform("invB", 1f / (activeLut.domainMax[2] - activeLut.domainMin[2]))
            val gains = if (useWb) WhiteBalanceMath.gains(settings.pro.wbKelvin, settings.pro.wbTint) else floatArrayOf(1f, 1f, 1f)
            shader.setFloatUniform("wbR", gains[0])
            shader.setFloatUniform("wbG", gains[1])
            shader.setFloatUniform("wbB", gains[2])
            previewView.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "image"))
            appliedGradeKey = gradeKey
        } catch (t: Throwable) {
            Log.e(TAG, "Preview grade failed", t)
            previewView.setRenderEffect(null)
            appliedGradeKey = "error"
            postMessage("Color preview is unavailable on this GPU")
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 3A feedback and histogram
    // ---------------------------------------------------------------------------------------------

    private fun onCaptureResult(result: TotalCaptureResult) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastResultUiAt < 90) return
        lastResultUiAt = now
        val iso = result.get(CaptureResult.SENSOR_SENSITIVITY)
        val exposure = result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
        val settings = currentSettings
        val manual = settings.pro.exposureManual
        _state.update { s ->
            s.copy(
                liveIso = iso ?: s.liveIso,
                liveShutterNs = exposure ?: s.liveShutterNs,
                autoIso = if (!manual && iso != null) iso else s.autoIso,
                autoShutterNs = if (!manual && exposure != null) exposure else s.autoShutterNs,
            )
        }
    }

    @SuppressLint("UnsafeOptInUsageError")
    private fun analyzeFrame(image: ImageProxy) {
        try {
            val now = SystemClock.elapsedRealtime()
            if (now - lastHistogramAt < 100) return
            lastHistogramAt = now
            val yPlane = image.planes.firstOrNull() ?: return
            val buffer = yPlane.buffer
            val width = image.width
            val height = image.height
            val rowStride = yPlane.rowStride
            val pixelStride = yPlane.pixelStride
            if (width <= 0 || height <= 0) return
            val stepX = (width / 160).coerceAtLeast(1)
            val stepY = (height / 100).coerceAtLeast(1)
            val bins = IntArray(64)
            var total = 0
            var sum = 0L
            var low = 0
            var high = 0
            var y = 0
            while (y < height) {
                val row = y * rowStride
                var x = 0
                while (x < width) {
                    val index = row + x * pixelStride
                    if (index < buffer.limit()) {
                        val v = buffer.get(index).toInt() and 0xFF
                        bins[(v * 64) / 256]++
                        total++
                        sum += v
                        if (v <= 4) low++
                        if (v >= 251) high++
                    }
                    x += stepX
                }
                y += stepY
            }
            if (total > 0) {
                _histogram.value = HistogramData(
                    bins = FloatArray(64) { bins[it] / total.toFloat() },
                    meanLuma = (sum.toFloat() / total) / 255f,
                    clippingLow = low / total.toFloat(),
                    clippingHigh = high / total.toFloat(),
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Histogram frame skipped", t)
        } finally {
            image.close()
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Focus, zoom, torch
    // ---------------------------------------------------------------------------------------------

    fun tapToFocus(x: Float, y: Float, settings: AppSettings) {
        val boundCamera = camera ?: return
        val capabilities = caps ?: return
        _state.update { it.copy(focusRing = x to y, focusRingSeq = it.focusRingSeq + 1) }
        val factory = previewView.meteringPointFactory
        val point = factory.createPoint(x.coerceIn(1f, previewView.width - 1f), y.coerceIn(1f, previewView.height - 1f))
        var flags = 0
        if (!settings.pro.focusManual) flags = flags or FocusMeteringAction.FLAG_AF
        if (!settings.pro.exposureManual) flags = flags or FocusMeteringAction.FLAG_AE
        if (flags == 0) {
            // Both exposure and focus are manual: nothing to meter, the ring is only visual feedback.
            return
        }
        val action = FocusMeteringAction.Builder(point, flags)
            .setAutoCancelDuration(5, TimeUnit.SECONDS)
            .build()
        val focusFuture = boundCamera.cameraControl.startFocusAndMetering(action)
        focusFuture.addListener({
            runCatching { focusFuture.get() }
        }, mainExecutor)
    }

    fun setZoomRatio(ratio: Float) {
        val boundCamera = camera ?: return
        val state = _state.value
        val clamped = ratio.coerceIn(state.minZoom.coerceAtLeast(0.1f), state.maxZoom.coerceAtLeast(1f))
        val zoomFuture = boundCamera.cameraControl.setZoomRatio(clamped)
        zoomFuture.addListener({
            runCatching { zoomFuture.get() }
        }, mainExecutor)
    }

    fun zoomByPinch(scaleFactor: Float) {
        val boundCamera = camera ?: return
        val zoomState = boundCamera.cameraInfo.zoomState.value ?: return
        val target = (zoomState.zoomRatio * scaleFactor)
            .coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        val zoomFuture = boundCamera.cameraControl.setZoomRatio(target)
        zoomFuture.addListener({
            runCatching { zoomFuture.get() }
        }, mainExecutor)
    }

    // ---------------------------------------------------------------------------------------------
    // Photo capture
    // ---------------------------------------------------------------------------------------------

    fun capturePhoto(settings: AppSettings, lut: Lut3D?) {
        if (_state.value.captureBusy || _state.value.recording) return
        if (countdownJob?.isActive == true) {
            countdownJob?.cancel()
            _state.update { it.copy(countdown = null) }
            return
        }
        if (settings.timer.seconds > 0) {
            countdownJob = scope.launch {
                for (s in settings.timer.seconds downTo 1) {
                    _state.update { it.copy(countdown = s) }
                    delay(1000)
                }
                _state.update { it.copy(countdown = null) }
                capturePhotoNow(settings, lut)
            }
        } else {
            capturePhotoNow(settings, lut)
        }
    }

    private fun capturePhotoNow(settings: AppSettings, lut: Lut3D?) {
        val capture = imageCapture ?: return
        if (_state.value.captureBusy) return
        _state.update { it.copy(captureBusy = true) }
        val useLut = isLutActive(lut, settings)
        val useWb = wbActive(settings)
        if (useLut || useWb) {
            captureProcessedPhoto(capture, settings, if (useLut) lut else null)
        } else {
            captureDirectPhoto(capture)
        }
    }

    private fun timestampName(prefix: String, ext: String): String =
        prefix + "_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + "." + ext

    private fun captureDirectPhoto(capture: ImageCapture) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, timestampName("WMC", "jpg"))
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/White Magic")
        }
        val options = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values,
        ).build()
        capture.takePicture(options, ioExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                val uri = outputFileResults.savedUri
                if (uri != null) {
                    _state.update {
                        it.copy(captureBusy = false, lastThumbUri = uri, lastThumbIsVideo = false)
                    }
                    postMessage("PHOTO SAVED")
                } else {
                    _state.update { it.copy(captureBusy = false) }
                    postMessage("PHOTO SAVED TO GALLERY")
                }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e(TAG, "Photo capture failed", exception)
                _state.update { it.copy(captureBusy = false) }
                postMessage("PHOTO FAILED: ${exception.message ?: "camera error"}")
            }
        })
    }

    private fun captureProcessedPhoto(capture: ImageCapture, settings: AppSettings, lut: Lut3D?) {
        val wbGains = if (wbActive(settings)) {
            WhiteBalanceMath.gains(settings.pro.wbKelvin, settings.pro.wbTint)
        } else {
            floatArrayOf(1f, 1f, 1f)
        }
        val intensity = settings.lutIntensity.coerceIn(0f, 1f)
        capture.takePicture(ioExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bytes = try {
                    val buffer = image.planes[0].buffer
                    ByteArray(buffer.remaining()).also { buffer.get(it) }
                } catch (t: Throwable) {
                    Log.e(TAG, "Could not read JPEG", t)
                    null
                } finally {
                    image.close()
                }
                if (bytes == null) {
                    _state.update { it.copy(captureBusy = false) }
                    postMessage("PHOTO FAILED: could not read image")
                    return
                }
                scope.launch { finishProcessedPhoto(bytes, lut, intensity, wbGains) }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e(TAG, "Photo capture failed", exception)
                _state.update { it.copy(captureBusy = false) }
                postMessage("PHOTO FAILED: ${exception.message ?: "camera error"}")
            }
        })
    }

    private suspend fun finishProcessedPhoto(bytes: ByteArray, lut: Lut3D?, intensity: Float, wbGains: FloatArray) {
        try {
            val uri = withContext(Dispatchers.IO) {
                val bitmap = decodeJpegRespectingExif(bytes) ?: throw IllegalStateException("Could not decode photo")
                val baked = LutBaker.bake(bitmap, lut, intensity, wbGains)
                if (baked !== bitmap) bitmap.recycle()
                val out = ByteArrayOutputStream(8 * 1024 * 1024)
                if (!baked.compress(Bitmap.CompressFormat.JPEG, 95, out)) {
                    baked.recycle()
                    throw IllegalStateException("Could not encode photo")
                }
                baked.recycle()
                saveJpegToGallery(out.toByteArray())
            }
            _state.update {
                it.copy(captureBusy = false, lastThumbUri = uri, lastThumbIsVideo = false)
            }
            postMessage(if (lut != null) "PHOTO SAVED · LUT BAKED" else "PHOTO SAVED · WB BAKED")
        } catch (t: Throwable) {
            Log.e(TAG, "Processed photo save failed", t)
            _state.update { it.copy(captureBusy = false) }
            postMessage("PHOTO FAILED: ${t.message ?: "save error"}")
        }
    }

    private fun decodeJpegRespectingExif(bytes: ByteArray): Bitmap? {
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true
            }
        ) ?: return null
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return decoded
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded) decoded.recycle()
            rotated
        }.getOrDefault(decoded)
    }

    private fun saveJpegToGallery(jpeg: ByteArray): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, timestampName("WMC", "jpg"))
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/White Magic")
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("MediaStore rejected the image")
        try {
            resolver.openOutputStream(uri)?.use { it.write(jpeg) }
                ?: throw IllegalStateException("Could not open gallery output")
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return uri
    }

    // ---------------------------------------------------------------------------------------------
    // Video recording
    // ---------------------------------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    fun startRecording(settings: AppSettings) {
        if (_state.value.recording || _state.value.binding || !_state.value.bound) return
        val capture = videoCapture ?: return
        val resolver = context.contentResolver
        try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, timestampName("WMC", "mp4"))
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/White Magic")
            }
            val options = MediaStoreOutputOptions.Builder(resolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                .setContentValues(values)
                .build()
            var pending = capture.output.prepareRecording(context, options)
            val audioGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            val withAudio = settings.audioEnabled && audioGranted
            if (withAudio) {
                pending = pending.withAudioEnabled()
            }
            val recording = pending.start(mainExecutor) { event -> handleVideoEvent(event) }
            activeRecording = recording
            _state.update { it.copy(recording = true, recordingPaused = false, recordingMs = 0L) }
            startRecordingTicker()
            if (settings.audioEnabled && !audioGranted) {
                postMessage("RECORDING WITHOUT AUDIO · MIC PERMISSION NOT GRANTED")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Could not start recording", t)
            activeRecording = null
            _state.update { it.copy(recording = false, recordingPaused = false) }
            postMessage("VIDEO FAILED: ${t.message ?: "recorder error"}")
        }
    }

    fun stopRecording() {
        val r = activeRecording ?: return
        runCatching { r.stop() }.onFailure {
            Log.w(TAG, "stopRecording", it)
            activeRecording = null
            timerJob?.cancel()
            _state.update { it.copy(recording = false, recordingPaused = false, recordingMs = 0L) }
        }
    }

    fun toggleRecordingPause() {
        val r = activeRecording ?: return
        if (_state.value.recordingPaused) {
            runCatching { r.resume() }
        } else {
            runCatching { r.pause() }
        }
    }

    fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        _state.update { it.copy(countdown = null) }
    }

    private fun startRecordingTicker() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(100)
                if (!_state.value.recordingPaused && _state.value.recording) {
                    _state.update { it.copy(recordingMs = it.recordingMs + 100L) }
                }
            }
        }
    }

    private fun handleVideoEvent(event: VideoRecordEvent) {
        when (event) {
            is VideoRecordEvent.Status -> {
                val ns = event.recordingStats.recordedDurationNanos
                _state.update { it.copy(recordingMs = ns / 1_000_000L) }
            }
            is VideoRecordEvent.Pause -> _state.update { it.copy(recordingPaused = true) }
            is VideoRecordEvent.Resume -> _state.update { it.copy(recordingPaused = false) }
            is VideoRecordEvent.Finalize -> {
                timerJob?.cancel()
                activeRecording = null
                val uri = event.outputResults.outputUri
                val failed = event.error != VideoRecordEvent.Finalize.ERROR_NONE
                val hasUri = uri != Uri.EMPTY
                _state.update {
                    it.copy(
                        recording = false,
                        recordingPaused = false,
                        recordingMs = 0L,
                        lastThumbUri = if (hasUri) uri else it.lastThumbUri,
                        lastThumbIsVideo = if (hasUri) true else it.lastThumbIsVideo,
                    )
                }
                if (hasUri && !failed) {
                    postMessage("VIDEO SAVED")
                } else if (hasUri) {
                    postMessage("VIDEO SAVED · RECORDER WARNING ${event.error}")
                } else if (failed) {
                    postMessage("VIDEO FAILED · CODE ${event.error}")
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Misc
    // ---------------------------------------------------------------------------------------------

    private fun postMessage(text: String) {
        _state.update { it.copy(message = text, messageSeq = it.messageSeq + 1) }
        Log.i(TAG, text)
    }

    fun release() {
        bindGeneration++
        timerJob?.cancel()
        countdownJob?.cancel()
        scope.cancel()
        runCatching { activeRecording?.stop() }
        activeRecording = null
        runCatching { provider?.unbindAll() }
        runCatching { analysis?.clearAnalyzer() }
        previewView.setRenderEffect(null)
        previewLutBitmap?.recycle()
        previewLutBitmap = null
        ioExecutor.shutdown()
        analysisExecutor.shutdown()
    }

    companion object {
        private const val TAG = "WhiteMagicEngine"
    }
}
