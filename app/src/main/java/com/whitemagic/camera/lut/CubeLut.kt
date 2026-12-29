package com.whitemagic.camera.lut

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** A parsed .cube 3D LUT. Data is laid out R-fastest, then G, then B. */
class Lut3D(
    val title: String,
    val size: Int,
    val domainMin: FloatArray,
    val domainMax: FloatArray,
    val data: FloatArray,
    val id: String = "builtin",
    val fileName: String = "",
) {
    fun lookup(r: Float, g: Float, b: Float): FloatArray {
        val n = size
        val rr = ((r - domainMin[0]) / (domainMax[0] - domainMin[0])).coerceIn(0f, 1f) * (n - 1)
        val gg = ((g - domainMin[1]) / (domainMax[1] - domainMin[1])).coerceIn(0f, 1f) * (n - 1)
        val bb = ((b - domainMin[2]) / (domainMax[2] - domainMin[2])).coerceIn(0f, 1f) * (n - 1)
        val r0 = floor(rr).toInt().coerceAtMost(n - 1)
        val g0 = floor(gg).toInt().coerceAtMost(n - 1)
        val b0 = floor(bb).toInt().coerceAtMost(n - 1)
        val r1 = min(r0 + 1, n - 1)
        val g1 = min(g0 + 1, n - 1)
        val b1 = min(b0 + 1, n - 1)
        val fr = rr - r0
        val fg = gg - g0
        val fb = bb - b0
        val out = FloatArray(3)
        for (c in 0..2) {
            val c000 = data[idx(r0, g0, b0) + c]
            val c100 = data[idx(r1, g0, b0) + c]
            val c010 = data[idx(r0, g1, b0) + c]
            val c110 = data[idx(r1, g1, b0) + c]
            val c001 = data[idx(r0, g0, b1) + c]
            val c101 = data[idx(r1, g0, b1) + c]
            val c011 = data[idx(r0, g1, b1) + c]
            val c111 = data[idx(r1, g1, b1) + c]
            val c00 = c000 + (c100 - c000) * fr
            val c10 = c010 + (c110 - c010) * fr
            val c01 = c001 + (c101 - c001) * fr
            val c11 = c011 + (c111 - c011) * fr
            val c0 = c00 + (c10 - c00) * fg
            val c1 = c01 + (c11 - c01) * fg
            out[c] = c0 + (c1 - c0) * fb
        }
        return out
    }

    private fun idx(r: Int, g: Int, b: Int) = (b * size * size + g * size + r) * 3

    /** 2D strip for the GPU: width = N*N (blue slices side by side, red inside each slice), height = N (green). */
    fun buildStripBitmap(): Bitmap {
        val n = size
        val w = n * n
        val pixels = IntArray(w * n)
        for (b in 0 until n) {
            for (g in 0 until n) {
                val row = g * w
                for (r in 0 until n) {
                    val si = idx(r, g, b)
                    val red = (data[si].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                    val green = (data[si + 1].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                    val blue = (data[si + 2].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                    pixels[row + b * n + r] = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
                }
            }
        }
        val bmp = Bitmap.createBitmap(pixels, w, n, Bitmap.Config.ARGB_8888)
        bmp.setPremultiplied(false)
        return bmp
    }

    companion object {
        const val MAX_SIZE = 65

        fun parse(text: String, id: String = "builtin", fileName: String = ""): Lut3D {
            var title = fileName.substringBeforeLast('.').ifBlank { "Untitled LUT" }
            var size = -1
            var oneDSize = -1
            val domainMin = floatArrayOf(0f, 0f, 0f)
            val domainMax = floatArrayOf(1f, 1f, 1f)
            val values = ArrayList<Float>(1024)

            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split(Regex("\\s+"))
                when (parts[0].uppercase()) {
                    "TITLE" -> title = line.substringAfter("TITLE").trim().trim('"').ifBlank { title }
                    "LUT_3D_SIZE" -> size = parts.getOrNull(1)?.toIntOrNull()
                        ?: throw IllegalArgumentException("Bad LUT_3D_SIZE")
                    "LUT_1D_SIZE" -> oneDSize = parts.getOrNull(1)?.toIntOrNull() ?: -1
                    "DOMAIN_MIN" -> if (parts.size >= 4) for (i in 0..2) domainMin[i] = parts[i + 1].toFloat()
                    "DOMAIN_MAX" -> if (parts.size >= 4) for (i in 0..2) domainMax[i] = parts[i + 1].toFloat()
                    "LUT_3D_INPUT_RANGE", "LUT_1D_INPUT_RANGE" -> {
                        if (parts.size >= 3) {
                            val lo = parts[1].toFloatOrNull() ?: 0f
                            val hi = parts[2].toFloatOrNull() ?: 1f
                            for (i in 0..2) {
                                domainMin[i] = lo
                                domainMax[i] = hi
                            }
                        }
                    }
                    "LUT_3D_OUTPUT_RANGE", "LUT_1D_OUTPUT_RANGE" -> { /* values are used as written */ }
                    else -> {
                        if (parts.size >= 3) {
                            val r = parts[0].toFloatOrNull()
                            val g = parts[1].toFloatOrNull()
                            val b = parts[2].toFloatOrNull()
                            if (r != null && g != null && b != null) {
                                values.add(r)
                                values.add(g)
                                values.add(b)
                            } else if (size >= 0) {
                                throw IllegalArgumentException("Invalid LUT data on line: $line")
                            }
                        }
                    }
                }
            }
            if (size < 0) {
                if (oneDSize > 0) throw IllegalArgumentException("1D LUTs are not supported. Export a 3D .cube LUT.")
                throw IllegalArgumentException("Missing LUT_3D_SIZE")
            }
            if (size !in 2..MAX_SIZE) {
                throw IllegalArgumentException("LUT size $size is outside the supported 2–$MAX_SIZE range")
            }
            val expected = size * size * size * 3
            if (values.size != expected) {
                throw IllegalArgumentException("Expected ${size * size * size} RGB entries, found ${values.size / 3}")
            }
            for (i in 0..2) {
                if (domainMax[i] <= domainMin[i]) throw IllegalArgumentException("Invalid DOMAIN_MIN / DOMAIN_MAX")
            }
            return Lut3D(
                title = title,
                size = size,
                domainMin = domainMin,
                domainMax = domainMax,
                data = values.toFloatArray(),
                id = id,
                fileName = fileName,
            )
        }
    }
}

/** Small helper used for CCT/tint digital white balance gains (6500 K = neutral). */
object WhiteBalanceMath {
    private fun kelvinToRgb(kelvin: Float): FloatArray {
        val t = (kelvin.coerceIn(1000f, 40000f) / 100f)
        val r: Float
        val g: Float
        val b: Float
        if (t <= 66f) {
            r = 255f
            g = 99.4708025861f * kotlin.math.ln(t) - 161.1195681661f
            b = if (t <= 19f) 0f else 138.5177312231f * kotlin.math.ln(t - 10f) - 305.0447927307f
        } else {
            r = 329.698727446f * (t - 60f).pow(-0.1332047592f)
            g = 288.1221695283f * (t - 60f).pow(-0.0755148492f)
            b = 255f
        }
        return floatArrayOf(r.coerceIn(0f, 255f), g.coerceIn(0f, 255f), b.coerceIn(0f, 255f))
    }

    /**
     * Returns RGB multipliers. Lower Kelvin cools the image and higher Kelvin warms it,
     * mirroring the direction of a camera's white balance setting.
     */
    fun gains(kelvin: Int, tint: Int): FloatArray {
        val ref = kelvinToRgb(6500f)
        val cur = kelvinToRgb(kelvin.toFloat())
        var r = ref[0] / max(cur[0], 1f)
        var g = ref[1] / max(cur[1], 1f)
        var b = ref[2] / max(cur[2], 1f)
        val t = tint.coerceIn(-50, 50) / 50f
        if (t > 0f) {
            g *= 1f - 0.28f * t
            r *= 1f + 0.04f * t
            b *= 1f + 0.06f * t
        } else if (t < 0f) {
            r *= 1f + 0.22f * (-t)
            b *= 1f + 0.10f * (-t)
            g *= 1f + 0.02f * (-t)
        }
        val m = max(r, max(g, b))
        return floatArrayOf(r / m, g / m, b / m)
    }
}

/** Applies digital white balance and a 3D LUT on the CPU, used to bake photos. */
object LutBaker {
    suspend fun bake(
        source: Bitmap,
        lut: Lut3D?,
        lutIntensity: Float,
        gains: FloatArray,
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val output = IntArray(w * h)
        val useLut = lut != null && lutIntensity > 0.001f
        val n = lut?.size ?: 2
        val n1 = (n - 1).toFloat()
        val lutData = lut?.data
        val dMinR = (lut?.domainMin?.get(0) ?: 0f)
        val dMinG = (lut?.domainMin?.get(1) ?: 0f)
        val dMinB = (lut?.domainMin?.get(2) ?: 0f)
        val invR = 1f / ((lut?.domainMax?.get(0) ?: 1f) - dMinR)
        val invG = 1f / ((lut?.domainMax?.get(1) ?: 1f) - dMinG)
        val invB = 1f / ((lut?.domainMax?.get(2) ?: 1f) - dMinB)
        val wr = gains[0]
        val wg = gains[1]
        val wb = gains[2]
        val cpu = Runtime.getRuntime().availableProcessors().coerceIn(1, 6)
        val chunkCount = (cpu * 2).coerceAtMost(h)
        val jobs = ArrayList<kotlinx.coroutines.Deferred<Unit>>(chunkCount)
        coroutineScope {
            for (chunk in 0 until chunkCount) {
                val start = (chunk.toLong() * h / chunkCount).toInt()
                val end = ((chunk + 1).toLong() * h / chunkCount).toInt()
                jobs += async {
                    for (i in start * w until end * w) {
                        val p = pixels[i]
                        val ar = ((p ushr 16) and 0xFF) / 255f
                        val ag = ((p ushr 8) and 0xFF) / 255f
                        val ab = (p and 0xFF) / 255f
                        val br = (ar * wr).coerceIn(0f, 1f)
                        val bg = (ag * wg).coerceIn(0f, 1f)
                        val bb = (ab * wb).coerceIn(0f, 1f)
                        var or = br
                        var og = bg
                        var ob = bb
                        if (useLut && lutData != null) {
                            val rr = ((br - dMinR) * invR).coerceIn(0f, 1f) * n1
                            val gg = ((bg - dMinG) * invG).coerceIn(0f, 1f) * n1
                            val bbq = ((bb - dMinB) * invB).coerceIn(0f, 1f) * n1
                            val r0 = floor(rr).toInt().coerceAtMost(n - 1)
                            val g0 = floor(gg).toInt().coerceAtMost(n - 1)
                            val b0 = floor(bbq).toInt().coerceAtMost(n - 1)
                            val r1 = min(r0 + 1, n - 1)
                            val g1 = min(g0 + 1, n - 1)
                            val b1 = min(b0 + 1, n - 1)
                            val fr = rr - r0
                            val fg = gg - g0
                            val fb = bbq - b0
                            val i000 = (b0 * n * n + g0 * n + r0) * 3
                            val i100 = (b0 * n * n + g0 * n + r1) * 3
                            val i010 = (b0 * n * n + g1 * n + r0) * 3
                            val i110 = (b0 * n * n + g1 * n + r1) * 3
                            val i001 = (b1 * n * n + g0 * n + r0) * 3
                            val i101 = (b1 * n * n + g0 * n + r1) * 3
                            val i011 = (b1 * n * n + g1 * n + r0) * 3
                            val i111 = (b1 * n * n + g1 * n + r1) * 3
                            val c0 = lutData[i000] + (lutData[i100] - lutData[i000]) * fr
                            val c1 = lutData[i010] + (lutData[i110] - lutData[i010]) * fr
                            val c2 = lutData[i001] + (lutData[i101] - lutData[i001]) * fr
                            val c3 = lutData[i011] + (lutData[i111] - lutData[i011]) * fr
                            val lr = (c0 + (c1 - c0) * fg) * (1f - fb) + (c2 + (c3 - c2) * fg) * fb
                            val g0c = lutData[i000 + 1] + (lutData[i100 + 1] - lutData[i000 + 1]) * fr
                            val g1c = lutData[i010 + 1] + (lutData[i110 + 1] - lutData[i010 + 1]) * fr
                            val g2c = lutData[i001 + 1] + (lutData[i101 + 1] - lutData[i001 + 1]) * fr
                            val g3c = lutData[i011 + 1] + (lutData[i111 + 1] - lutData[i011 + 1]) * fr
                            val lg = (g0c + (g1c - g0c) * fg) * (1f - fb) + (g2c + (g3c - g2c) * fg) * fb
                            val b0c = lutData[i000 + 2] + (lutData[i100 + 2] - lutData[i000 + 2]) * fr
                            val b1c = lutData[i010 + 2] + (lutData[i110 + 2] - lutData[i010 + 2]) * fr
                            val b2c = lutData[i001 + 2] + (lutData[i101 + 2] - lutData[i001 + 2]) * fr
                            val b3c = lutData[i011 + 2] + (lutData[i111 + 2] - lutData[i011 + 2]) * fr
                            val lb = (b0c + (b1c - b0c) * fg) * (1f - fb) + (b2c + (b3c - b2c) * fg) * fb
                            or = br + (lr.coerceIn(0f, 1f) - br) * lutIntensity
                            og = bg + (lg.coerceIn(0f, 1f) - bg) * lutIntensity
                            ob = bb + (lb.coerceIn(0f, 1f) - bb) * lutIntensity
                        }
                        val a = p ushr 24
                        output[i] = (a shl 24) or
                            ((or * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                            ((og * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                            ((ob * 255f + 0.5f).toInt().coerceIn(0, 255))
                    }
                }
            }
        }
        jobs.awaitAll()
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(output, 0, w, 0, 0, w, h)
        result
    }
}

/** Built-in identity LUT keeps the shader's LUT binding valid when no creative LUT is selected. */
fun identityLut(id: String = "identity"): Lut3D {
    val data = FloatArray(2 * 2 * 2 * 3)
    var i = 0
    for (b in 0..1) for (g in 0..1) for (r in 0..1) {
        data[i++] = r.toFloat()
        data[i++] = g.toFloat()
        data[i++] = b.toFloat()
    }
    return Lut3D("None", 2, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f), data, id, "")
}

sealed interface LutEntry {
    data class Loaded(val lut: Lut3D) : LutEntry
    data class Broken(val fileName: String, val message: String) : LutEntry
}

/** Stores imported .cube files in app-private storage; no storage permission is required. */
class LutRepository(private val context: Context) {
    private val dir: File get() = File(context.filesDir, "luts").apply { mkdirs() }

    suspend fun list(): List<Lut3D> = withContext(Dispatchers.IO) {
        dir.listFiles { f -> f.isFile && f.name.endsWith(".cube", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { f ->
                runCatching { Lut3D.parse(f.readText(), id = f.name, fileName = f.name) }.getOrNull()
            } ?: emptyList()
    }

    suspend fun load(id: String): Lut3D? = withContext(Dispatchers.IO) {
        runCatching { Lut3D.parse(File(dir, id).readText(), id = id, fileName = id) }.getOrNull()
    }

    /** Copies and validates a user-picked .cube document. Throws with a user-readable reason. */
    suspend fun import(uri: Uri, displayName: String?): Lut3D = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IOException("Could not open the selected file")
        if (text.length > 12 * 1024 * 1024) throw IllegalArgumentException("LUT file is larger than 12 MB")
        // Validate first with a temporary id, then persist under a safe unique name.
        val parsed = Lut3D.parse(text, fileName = displayName ?: "Imported LUT")
        val safeBase = (displayName ?: parsed.title).substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_\\-]"), "_")
            .take(32).ifBlank { "lut" }
        val id = "lut_${System.currentTimeMillis()}_$safeBase.cube"
        File(dir, id).writeText(text)
        Lut3D(
            title = parsed.title,
            size = parsed.size,
            domainMin = parsed.domainMin,
            domainMax = parsed.domainMax,
            data = parsed.data,
            id = id,
            fileName = displayName ?: id,
        )
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        File(dir, id).delete()
        Unit
    }
}

/** AGSL RuntimeShader source for the live viewfinder grade (API 33+). */
fun buildAgslShader(): String = """
    uniform shader image;
    uniform shader lut;
    uniform float lutEnabled;
    uniform float lutSize;
    uniform float intensity;
    uniform float dMinR;
    uniform float dMinG;
    uniform float dMinB;
    uniform float invR;
    uniform float invG;
    uniform float invB;
    uniform float wbR;
    uniform float wbG;
    uniform float wbB;

    half4 main(float2 p) {
        half4 src = image.eval(p);
        float3 c = clamp(float3(src.rgb) * float3(wbR, wbG, wbB), 0.0, 1.0);
        if (lutEnabled > 0.5 && intensity > 0.001) {
            float3 n = float3(lutSize - 1.0);
            float3 q = clamp((c - float3(dMinR, dMinG, dMinB)) * float3(invR, invG, invB), 0.0, 1.0) * n;
            float3 lo = floor(q);
            float3 f = q - lo;
            float r0 = lo.r;
            float g0 = lo.g;
            float b0 = lo.b;
            float r1 = min(r0 + 1.0, n.r);
            float g1 = min(g0 + 1.0, n.g);
            float b1 = min(b0 + 1.0, n.b);
            float4 c000 = lut.eval(float2(b0 * lutSize + r0 + 0.5, g0 + 0.5));
            float4 c100 = lut.eval(float2(b0 * lutSize + r1 + 0.5, g0 + 0.5));
            float4 c010 = lut.eval(float2(b0 * lutSize + r0 + 0.5, g1 + 0.5));
            float4 c110 = lut.eval(float2(b0 * lutSize + r1 + 0.5, g1 + 0.5));
            float4 c001 = lut.eval(float2(b1 * lutSize + r0 + 0.5, g0 + 0.5));
            float4 c101 = lut.eval(float2(b1 * lutSize + r1 + 0.5, g0 + 0.5));
            float4 c011 = lut.eval(float2(b1 * lutSize + r0 + 0.5, g1 + 0.5));
            float4 c111 = lut.eval(float2(b1 * lutSize + r1 + 0.5, g1 + 0.5));
            float3 c00 = mix(float3(c000.rgb), float3(c100.rgb), f.r);
            float3 c10 = mix(float3(c010.rgb), float3(c110.rgb), f.r);
            float3 c01 = mix(float3(c001.rgb), float3(c101.rgb), f.r);
            float3 c11 = mix(float3(c011.rgb), float3(c111.rgb), f.r);
            float3 graded = clamp(mix(mix(c00, c10, f.g), mix(c01, c11, f.g), f.b), 0.0, 1.0);
            c = mix(c, graded, clamp(intensity, 0.0, 1.0));
        }
        return half4(half3(c), src.a);
    }
""".trimIndent()
