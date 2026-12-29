package com.whitemagic.camera.camera

import android.content.Context
import android.content.SharedPreferences
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import org.json.JSONObject

enum class CaptureMode { PHOTO, VIDEO }
enum class LensFacing { BACK, FRONT }
enum class Stabilization(val label: String) { OFF("OFF"), OIS("OIS"), ACTION("OIS+EIS") }
enum class VideoResolution(val label: String, val longLabel: String) { HD("720P", "720P · HD"), FHD("1080P", "1080P · FHD"), UHD("4K", "2160P · 4K") }
enum class PhotoAspect(val label: String) { RATIO_4_3("4:3"), RATIO_16_9("16:9") }
enum class GridMode(val label: String) { OFF("OFF"), THIRDS("THIRDS"), CENTER("CROSS"), GOLDEN("PHI GRID") }
enum class GuideMode(val label: String, val ratio: Float?) {
    NONE("FULL FRAME", null),
    SCOPE_2_39("2.39:1", 2.39f),
    FLAT_1_85("1.85:1", 1.85f),
    SQUARE("1:1", 1f),
    SOCIAL_4_5("4:5", 0.8f),
    VERTICAL_9_16("9:16", 0.5625f)
}
enum class TimerDelay(val seconds: Int, val label: String) { OFF(0, "OFF"), S3(3, "3S"), S10(10, "10S") }
enum class FlashModeSetting(val label: String) { OFF("OFF"), AUTO("AUTO"), ON("ON") }

data class ProSettings(
    val isoManual: Boolean = false,
    val iso: Int = 400,
    val shutterManual: Boolean = false,
    val shutterNs: Long = 16_666_667L,
    val evIndex: Int = 0,
    val focusManual: Boolean = false,
    val focusDiopters: Float = 0f,
    val wbManual: Boolean = false,
    val wbKelvin: Int = 5600,
    val wbTint: Int = 0,
) {
    val exposureManual: Boolean get() = isoManual || shutterManual
}

data class AppSettings(
    val mode: CaptureMode = CaptureMode.PHOTO,
    val lens: LensFacing = LensFacing.BACK,
    val stabilization: Stabilization = Stabilization.ACTION,
    val videoResolution: VideoResolution = VideoResolution.UHD,
    val videoFps: Int = 30,
    val videoBitrateMbps: Int = 0,
    val audioEnabled: Boolean = true,
    val photoAspect: PhotoAspect = PhotoAspect.RATIO_4_3,
    val flash: FlashModeSetting = FlashModeSetting.OFF,
    val timer: TimerDelay = TimerDelay.OFF,
    val grid: GridMode = GridMode.THIRDS,
    val guide: GuideMode = GuideMode.NONE,
    val level: Boolean = true,
    val histogram: Boolean = false,
    val selectedLutId: String? = null,
    val lutEnabled: Boolean = true,
    val lutIntensity: Float = 1f,
    val pro: ProSettings = ProSettings(),
) {
    /** Changes to these fields require the camera session to be rebuilt. */
    val rebindKey: String
        get() = listOf(mode, lens, photoAspect, videoResolution, videoFps, histogram, videoBitrateMbps).joinToString("|")
}

data class LensCapabilities(
    val cameraId: String,
    val facing: LensFacing,
    val focalLengthMm: Float,
    val equivalentMm: Float,
    val aperture: Float,
    val isoMin: Int,
    val isoMax: Int,
    val exposureMinNs: Long,
    val exposureMaxNs: Long,
    val focusMaxDiopters: Float,
    val hasOis: Boolean,
    val hasEis: Boolean,
    val hasFlash: Boolean,
    val minZoom: Float,
    val maxZoom: Float,
    val hardwareLevel: String,
    val megapixels: Float,
    val physicalIds: List<String>,
    val supportsManualSensor: Boolean,
    val supportsManualPostProcessing: Boolean,
) {
    val focal35mm: String get() = "${equivalentMm.toInt()}MM"
    val apertureLabel: String get() = "F${"%.2f".format(java.util.Locale.US, aperture)}"

    val isoValues: List<Int>
        get() {
            val presets = listOf(50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800, 16000, 25600)
            val list = presets.filter { it in isoMin..isoMax }.toMutableList()
            if (isoMin !in list) list.add(0, isoMin)
            if (isoMax !in list) list.add(isoMax)
            return list.distinct().sorted()
        }

    /** Exposure presets in nanoseconds, fastest first. */
    val shutterValues: List<Long>
        get() {
            val denoms = listOf(8000, 6400, 5000, 4000, 3200, 2500, 2000, 1600, 1250, 1000, 800, 640, 500, 400, 320, 250, 200, 160, 125, 100, 80, 60, 50, 40, 30, 25, 20, 15, 12, 10, 8, 6, 5, 4, 3, 2)
            val list = denoms.map { 1_000_000_000L / it }.filter { it in exposureMinNs..exposureMaxNs }.toMutableList()
            list.add(1_000_000_000L)
            list.add(2_000_000_000L)
            list.add(4_000_000_000L)
            list.add(8_000_000_000L)
            list.add(15_000_000_000L)
            val filtered = list.filter { it in exposureMinNs..exposureMaxNs }.distinct()
            return if (filtered.isNotEmpty()) filtered.sorted() else listOf(exposureMinNs)
        }
}

object CameraCapabilities {
    fun read(context: Context, facing: LensFacing): LensCapabilities? {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        return try {
            val ids = manager.cameraIdList
            data class Entry(val id: String, val chars: CameraCharacteristics)
            val matching = ids.mapNotNull { id ->
                runCatching { Entry(id, manager.getCameraCharacteristics(id)) }.getOrNull()
            }.filter { (it.chars.get(CameraCharacteristics.LENS_FACING) ?: -1) == facing.cameraFacing }
            if (matching.isEmpty()) return null
            val chosen = if (facing == LensFacing.BACK) {
                matching.filter { e ->
                    val caps = e.chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
                    caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)
                }.maxByOrNull { e ->
                    (e.chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.let { it.width * it.height }) ?: 0f
                } ?: matching.maxByOrNull { e ->
                    (e.chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.let { it.width * it.height }) ?: 0f
                }!!
            } else {
                matching.first()
            }
            build(chosen.id, chosen.chars, facing)
        } catch (t: Throwable) {
            null
        }
    }

    private val LensFacing.cameraFacing: Int
        get() = if (this == LensFacing.BACK) CameraCharacteristics.LENS_FACING_BACK else CameraCharacteristics.LENS_FACING_FRONT

    private fun build(id: String, c: CameraCharacteristics, facing: LensFacing): LensCapabilities {
        val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 0f
        val sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val sensorW = sensor?.width ?: 0f
        val equiv = if (sensorW > 0f) focal / sensorW * 36f else 0f
        val aperture = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull() ?: 0f
        val iso = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val exposure = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val focus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val oisModes = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0)
        val eisModes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES) ?: IntArray(0)
        val flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: false
        val zoomRange = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        val maxDigital = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f
        val minZoom = zoomRange?.lower ?: 1f
        val maxZoom = zoomRange?.upper ?: maxDigital
        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val pixelArray = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
        val mp = if (pixelArray != null) pixelArray.width * pixelArray.height / 1_000_000f else 0f
        val level = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL 3"
            else -> "EXTERNAL"
        }
        val physical = runCatching { c.physicalCameraIds.toList() }.getOrDefault(emptyList())
        return LensCapabilities(
            cameraId = id,
            facing = facing,
            focalLengthMm = focal,
            equivalentMm = equiv,
            aperture = aperture,
            isoMin = iso?.lower ?: 100,
            isoMax = iso?.upper ?: 3200,
            exposureMinNs = exposure?.lower ?: 100_000L,
            exposureMaxNs = exposure?.upper ?: 100_000_000L,
            focusMaxDiopters = focus,
            hasOis = oisModes.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON),
            hasEis = eisModes.contains(CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON),
            hasFlash = flash,
            minZoom = minZoom.coerceAtLeast(0.1f),
            maxZoom = maxZoom.coerceAtLeast(minZoom),
            hardwareLevel = level,
            megapixels = mp,
            physicalIds = physical,
            supportsManualSensor = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR),
            supportsManualPostProcessing = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING),
        )
    }

    private fun ByteArray.toStrings(): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (b in this) {
            if (b.toInt() == 0) {
                if (cur.isNotEmpty()) {
                    out.add(cur.toString())
                    cur.clear()
                }
            } else cur.append(b.toInt().toChar())
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }
}

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("white_magic_settings", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val raw = prefs.getString("settings_json", null) ?: return AppSettings()
        return runCatching { fromJson(JSONObject(raw)) }.getOrDefault(AppSettings())
    }

    fun save(s: AppSettings) {
        runCatching { prefs.edit().putString("settings_json", toJson(s).toString()).apply() }
    }

    private fun toJson(s: AppSettings): JSONObject = JSONObject().apply {
        put("mode", s.mode.name)
        put("lens", s.lens.name)
        put("stabilization", s.stabilization.name)
        put("videoResolution", s.videoResolution.name)
        put("videoFps", s.videoFps)
        put("videoBitrateMbps", s.videoBitrateMbps)
        put("audioEnabled", s.audioEnabled)
        put("photoAspect", s.photoAspect.name)
        put("flash", s.flash.name)
        put("timer", s.timer.name)
        put("grid", s.grid.name)
        put("guide", s.guide.name)
        put("level", s.level)
        put("histogram", s.histogram)
        put("selectedLutId", s.selectedLutId ?: JSONObject.NULL)
        put("lutEnabled", s.lutEnabled)
        put("lutIntensity", s.lutIntensity.toDouble())
        put("pro", JSONObject().apply {
            put("isoManual", s.pro.isoManual)
            put("iso", s.pro.iso)
            put("shutterManual", s.pro.shutterManual)
            put("shutterNs", s.pro.shutterNs)
            put("evIndex", s.pro.evIndex)
            put("focusManual", s.pro.focusManual)
            put("focusDiopters", s.pro.focusDiopters.toDouble())
            put("wbManual", s.pro.wbManual)
            put("wbKelvin", s.pro.wbKelvin)
            put("wbTint", s.pro.wbTint)
        })
    }

    private fun fromJson(o: JSONObject): AppSettings {
        val d = AppSettings()
        val p = o.optJSONObject("pro") ?: JSONObject()
        fun <T : Enum<T>> enum(name: String, values: Array<T>, fallback: T): T =
            values.firstOrNull { it.name == name } ?: fallback
        return AppSettings(
            mode = enum(o.optString("mode", d.mode.name), CaptureMode.values(), d.mode),
            lens = enum(o.optString("lens", d.lens.name), LensFacing.values(), d.lens),
            stabilization = enum(o.optString("stabilization", d.stabilization.name), Stabilization.values(), d.stabilization),
            videoResolution = enum(o.optString("videoResolution", d.videoResolution.name), VideoResolution.values(), d.videoResolution),
            videoFps = o.optInt("videoFps", d.videoFps).takeIf { it in listOf(24, 30, 60) } ?: d.videoFps,
            videoBitrateMbps = o.optInt("videoBitrateMbps", d.videoBitrateMbps).coerceIn(0, 200),
            audioEnabled = o.optBoolean("audioEnabled", d.audioEnabled),
            photoAspect = enum(o.optString("photoAspect", d.photoAspect.name), PhotoAspect.values(), d.photoAspect),
            flash = enum(o.optString("flash", d.flash.name), FlashModeSetting.values(), d.flash),
            timer = enum(o.optString("timer", d.timer.name), TimerDelay.values(), d.timer),
            grid = enum(o.optString("grid", d.grid.name), GridMode.values(), d.grid),
            guide = enum(o.optString("guide", d.guide.name), GuideMode.values(), d.guide),
            level = o.optBoolean("level", d.level),
            histogram = o.optBoolean("histogram", d.histogram),
            selectedLutId = if (o.isNull("selectedLutId")) null else o.optString("selectedLutId").takeIf { it.isNotBlank() },
            lutEnabled = o.optBoolean("lutEnabled", d.lutEnabled),
            lutIntensity = o.optDouble("lutIntensity", d.lutIntensity.toDouble()).toFloat().coerceIn(0f, 1f),
            pro = ProSettings(
                isoManual = p.optBoolean("isoManual", d.pro.isoManual),
                iso = p.optInt("iso", d.pro.iso),
                shutterManual = p.optBoolean("shutterManual", d.pro.shutterManual),
                shutterNs = p.optLong("shutterNs", d.pro.shutterNs),
                evIndex = p.optInt("evIndex", d.pro.evIndex).coerceIn(-12, 12),
                focusManual = p.optBoolean("focusManual", d.pro.focusManual),
                focusDiopters = p.optDouble("focusDiopters", d.pro.focusDiopters.toDouble()).toFloat().coerceAtLeast(0f),
                wbManual = p.optBoolean("wbManual", d.pro.wbManual),
                wbKelvin = p.optInt("wbKelvin", d.pro.wbKelvin).coerceIn(2000, 10000),
                wbTint = p.optInt("wbTint", d.pro.wbTint).coerceIn(-50, 50),
            ),
        )
    }
}

fun formatShutter(ns: Long): String {
    if (ns <= 0L) return "—"
    if (ns >= 1_000_000_000L) {
        val tenths = Math.round(ns / 100_000_000.0).toInt()
        return if (tenths % 10 == 0) "${tenths / 10}s" else "${tenths / 10}.${tenths % 10}s"
    }
    val denom = Math.round(1_000_000_000.0 / ns)
    return "1/$denom"
}

fun formatFocus(diopters: Float): String {
    if (diopters <= 0.01f) return "∞"
    val m = 1f / diopters
    return if (m >= 1f) String.format(java.util.Locale.US, "%.1fm", m) else String.format(java.util.Locale.US, "%.2fm", m)
}
