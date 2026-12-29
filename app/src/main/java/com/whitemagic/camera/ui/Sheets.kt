package com.whitemagic.camera.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whitemagic.camera.camera.AppSettings
import com.whitemagic.camera.camera.EngineState
import com.whitemagic.camera.camera.FlashModeSetting
import com.whitemagic.camera.camera.GridMode
import com.whitemagic.camera.camera.GuideMode
import com.whitemagic.camera.camera.LensCapabilities
import com.whitemagic.camera.camera.PhotoAspect
import com.whitemagic.camera.camera.Stabilization
import com.whitemagic.camera.camera.TimerDelay
import com.whitemagic.camera.camera.VideoResolution
import com.whitemagic.camera.camera.formatFocus
import com.whitemagic.camera.camera.formatShutter
import com.whitemagic.camera.lut.Lut3D
import com.whitemagic.camera.lut.WhiteBalanceMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface WmSheet {
    data object Iso : WmSheet
    data object Shutter : WmSheet
    data object Ev : WmSheet
    data object Focus : WmSheet
    data object Wb : WmSheet
    data object Stab : WmSheet
    data object Resolution : WmSheet
    data object Fps : WmSheet
    data object Bitrate : WmSheet
    data object Aspect : WmSheet
    data object Flash : WmSheet
    data object Timer : WmSheet
    data object Grid : WmSheet
    data object Guide : WmSheet
    data object Lut : WmSheet
    data object Menu : WmSheet
}

typealias SettingsUpdate = ((AppSettings) -> AppSettings) -> Unit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WmSheetHost(
    sheet: WmSheet?,
    settings: AppSettings,
    state: EngineState,
    caps: LensCapabilities?,
    luts: List<Lut3D>,
    activeLut: Lut3D?,
    lutError: String?,
    hasMic: Boolean,
    onDismiss: () -> Unit,
    onUpdate: SettingsUpdate,
    onImportLut: () -> Unit,
    onSelectLut: (Lut3D) -> Unit,
    onDeleteLut: (Lut3D) -> Unit,
    onRequestMic: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onReset: () -> Unit,
) {
    if (sheet == null) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WmColors.Black,
        contentColor = WmColors.White,
        scrimColor = Color.Black.copy(alpha = 0.74f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(34.dp)
                        .height(3.dp)
                        .background(WmColors.White20, RoundedCornerShape(100.dp)),
                )
            }
        },
    ) {
        if (sheet == WmSheet.Lut) {
            LutSheetContent(
                settings, luts, activeLut, lutError,
                onDismiss, onUpdate, onImportLut, onSelectLut, onDeleteLut,
            )
            return@ModalBottomSheet
        }
        if (sheet == WmSheet.Menu) {
            MenuSheetContent(
                settings, caps, luts, hasMic,
                onDismiss, onUpdate, onRequestMic, onOpenAppSettings, onReset,
            )
            return@ModalBottomSheet
        }
        val c = caps
        if (c == null) {
            SheetFrame("WHITE MAGIC", "UNAVAILABLE", onDismiss) {
                WmNote("THIS LENS REPORTED NO CAMERA CAPABILITIES. RECONNECT THE CAMERA AND TRY AGAIN.")
            }
            return@ModalBottomSheet
        }
        when (sheet) {
            WmSheet.Iso -> IsoSheet(c, settings, state, onDismiss, onUpdate)
            WmSheet.Shutter -> ShutterSheet(c, settings, state, onDismiss, onUpdate)
            WmSheet.Ev -> EvSheet(settings, onDismiss, onUpdate)
            WmSheet.Focus -> FocusSheet(c, settings, onDismiss, onUpdate)
            WmSheet.Wb -> WbSheet(settings, onDismiss, onUpdate)
            WmSheet.Stab -> StabSheet(c, settings, onDismiss, onUpdate)
            WmSheet.Resolution -> ResolutionSheet(settings, onDismiss, onUpdate)
            WmSheet.Fps -> FpsSheet(settings, onDismiss, onUpdate)
            WmSheet.Bitrate -> BitrateSheet(settings, onDismiss, onUpdate)
            WmSheet.Aspect -> AspectSheet(settings, onDismiss, onUpdate)
            WmSheet.Flash -> FlashSheet(c, settings, onDismiss, onUpdate)
            WmSheet.Timer -> TimerSheet(settings, onDismiss, onUpdate)
            WmSheet.Grid -> GridSheet(settings, onDismiss, onUpdate)
            WmSheet.Guide -> GuideSheet(settings, onDismiss, onUpdate)
            else -> Unit
        }
    }
}

/** Shared sheet header + padded, vertically scrollable body. */
@Composable
private fun SheetFrame(
    overline: String,
    title: String,
    onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                WmLabel(overline, color = WmColors.Dim, size = 8, spacing = 2f)
                Spacer(Modifier.height(3.dp))
                Text(
                    text = title,
                    color = WmColors.White,
                    fontFamily = WmFonts.Doto,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    letterSpacing = 0.8.sp,
                )
            }
            WmRoundIconButton(WmIcon.Close, onClose, size = 38.dp, iconSize = 15.dp)
        }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
private fun RangeLabels(left: String, right: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        WmLabel(left, color = WmColors.Dim, size = 8, spacing = 0.8f)
        WmLabel(right, color = WmColors.Dim, size = 8, spacing = 0.8f)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetChips(
    presets: List<Pair<String, Boolean>>,
    onClick: (Int) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEachIndexed { index, (label, selected) ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) WmColors.White else WmColors.Black)
                    .border(1.dp, if (selected) WmColors.White else WmColors.Line, RoundedCornerShape(8.dp))
                    .clickable { onClick(index) }
                    .padding(horizontal = 11.dp, vertical = 7.dp),
            ) {
                Text(
                    text = label,
                    color = if (selected) WmColors.Black else WmColors.White70,
                    fontFamily = WmFonts.Mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                    letterSpacing = 0.7.sp,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Exposure sheets
// ---------------------------------------------------------------------------------------------

@Composable
private fun IsoSheet(c: LensCapabilities, settings: AppSettings, state: EngineState, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    val pro = settings.pro
    val values = c.isoValues
    val manual = pro.isoManual
    val live = if (manual) pro.iso else state.liveIso
    val nearest = values.indices.minByOrNull { abs(values[it] - live) } ?: 0
    SheetFrame("EXPOSURE · SENSITIVITY", "ISO", onClose) {
        WmSegmented(listOf("AUTO", "MANUAL"), if (manual) 1 else 0) { choice ->
            if (choice == 1) {
                val target = values[nearest]
                onUpdate { it.copy(pro = it.pro.copy(isoManual = true, iso = target)) }
            } else {
                onUpdate { it.copy(pro = it.pro.copy(isoManual = false)) }
            }
        }
        Spacer(Modifier.height(16.dp))
        WmReadout(
            value = "ISO $live",
            caption = if (manual) "MANUAL GAIN" else "AUTO · LIVE FROM 3A",
        )
        Spacer(Modifier.height(2.dp))
        WmLabel("NATIVE RANGE ${c.isoMin} – ${c.isoMax} · ${c.equivalentMmLabel}", color = WmColors.Gray, size = 8, spacing = 0.8f)
        Spacer(Modifier.height(6.dp))
        WmSlider(
            value = nearest.toFloat(),
            onValueChange = { raw ->
                val i = raw.roundToInt().coerceIn(0, values.lastIndex)
                if (!manual || values[i] != pro.iso) {
                    onUpdate { it.copy(pro = it.pro.copy(isoManual = true, iso = values[i])) }
                }
            },
            valueRange = 0f..max(1, values.lastIndex).toFloat(),
            steps = (values.size - 2).coerceAtLeast(0),
            enabled = manual,
        )
        RangeLabels("${c.isoMin} · CLEAN", "${c.isoMax} · GRAIN")
        Spacer(Modifier.height(12.dp))
        WmNote(
            "MANUAL ISO LOCKS AUTO EXPOSURE AND DRIVES SENSOR SENSITIVITY DIRECTLY. WHEN ONLY ISO IS MANUAL, " +
                "SHUTTER STAYS AT THE LAST AUTO VALUE. HIGHER ISO BRIGHTENS THE IMAGE AND ADDS NOISE."
        )
    }
}

@Composable
private fun ShutterSheet(c: LensCapabilities, settings: AppSettings, state: EngineState, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    val pro = settings.pro
    val values = c.shutterValues
    val manual = pro.shutterManual
    val live = (if (manual) pro.shutterNs else state.liveShutterNs).coerceIn(c.exposureMinNs, c.exposureMaxNs)
    val nearest = values.indices.minByOrNull {
        abs(ln(values[it].toDouble().coerceAtLeast(1.0)) - ln(live.toDouble().coerceAtLeast(1.0)))
    } ?: 0
    SheetFrame("EXPOSURE · TIME", "SHUTTER", onClose) {
        WmSegmented(listOf("AUTO", "MANUAL"), if (manual) 1 else 0) { choice ->
            if (choice == 1) {
                val target = values[nearest]
                onUpdate { it.copy(pro = it.pro.copy(shutterManual = true, shutterNs = target)) }
            } else {
                onUpdate { it.copy(pro = it.pro.copy(shutterManual = false)) }
            }
        }
        Spacer(Modifier.height(16.dp))
        WmReadout(
            value = formatShutter(live),
            caption = if (manual) "MANUAL EXPOSURE TIME" else "AUTO · LIVE FROM 3A",
        )
        Spacer(Modifier.height(2.dp))
        val ms = live / 1_000_000.0
        WmLabel(
            if (ms >= 1000.0) String.format(Locale.US, "%.2f S EXPOSURE · LONG EXPOSURE", ms / 1000.0)
            else String.format(Locale.US, "%.2f MS EXPOSURE", ms),
            color = WmColors.Gray, size = 8, spacing = 0.8f,
        )
        Spacer(Modifier.height(6.dp))
        WmSlider(
            value = nearest.toFloat(),
            onValueChange = { raw ->
                val i = raw.roundToInt().coerceIn(0, values.lastIndex)
                if (!manual || values[i] != pro.shutterNs) {
                    onUpdate { it.copy(pro = it.pro.copy(shutterManual = true, shutterNs = values[i])) }
                }
            },
            valueRange = 0f..max(1, values.lastIndex).toFloat(),
            steps = (values.size - 2).coerceAtLeast(0),
            enabled = manual,
        )
        RangeLabels(
            "FAST ${formatShutter(values.first())}",
            "LONG ${formatShutter(values.last())}",
        )
        Spacer(Modifier.height(12.dp))
        WmNote(
            "MANUAL SHUTTER OVERRIDES AUTO EXPOSURE. LONG TIMES (1 S AND UP) NEED A STEADY SUPPORT — " +
                "HANDHELD SHOTS WILL BLUR. HARDWARE RANGE ON THIS LENS: ${formatShutter(c.exposureMinNs)} – ${formatShutter(c.exposureMaxNs)}."
        )
    }
}

@Composable
private fun EvSheet(settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    val pro = settings.pro
    val locked = pro.exposureManual
    val ev = pro.evIndex
    val evText = String.format(Locale.US, "%+.1f EV", ev / 6f)
    SheetFrame("EXPOSURE · COMPENSATION", "EV", onClose) {
        WmReadout(
            value = if (ev == 0) "0.0 EV" else evText,
            caption = if (locked) "LOCKED · MANUAL EXPOSURE ACTIVE" else "AUTO EXPOSURE COMPENSATION",
            valueColor = if (locked) WmColors.Dim else WmColors.White,
        )
        Spacer(Modifier.height(8.dp))
        WmSlider(
            value = ev.toFloat(),
            onValueChange = { raw ->
                val v = raw.roundToInt().coerceIn(-12, 12)
                if (v != pro.evIndex) onUpdate { it.copy(pro = it.pro.copy(evIndex = v)) }
            },
            valueRange = -12f..12f,
            steps = 23,
            enabled = !locked,
        )
        RangeLabels("−2.0 EV · DARKER", "+2.0 EV · BRIGHTER")
        Spacer(Modifier.height(10.dp))
        val presets = listOf(-12, -6, 0, 6, 12)
        PresetChips(
            presets = presets.map { value ->
                val label = when {
                    value > 0 -> "+${value / 6} EV"
                    value < 0 -> "−${-value / 6} EV"
                    else -> "0 EV"
                }
                label to (value == ev)
            },
            onClick = { index ->
                if (!locked) onUpdate { it.copy(pro = it.pro.copy(evIndex = presets[index])) }
            },
        )
        Spacer(Modifier.height(12.dp))
        WmNote(
            if (locked) "EV COMPENSATION ONLY APPLIES IN AUTO EXPOSURE. SET ISO AND SHUTTER BACK TO AUTO TO USE IT."
            else "±2 EV IN 1/6 EV STEPS (HARDWARE AE COMPENSATION STEP). NEGATIVE DARKENS, POSITIVE BRIGHTENS; BACKGROUND EXPOSURE SHIFTS WITH THE SUBJECT."
        )
    }
}

@Composable
private fun FocusSheet(c: LensCapabilities, settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    val pro = settings.pro
    val maxD = c.focusMaxDiopters
    val supported = maxD > 0.01f
    val manual = pro.focusManual && supported
    val diopters = pro.focusDiopters.coerceIn(0f, maxD.coerceAtLeast(0f))
    SheetFrame("LENS · FOCUS", "FOCUS", onClose) {
        WmSegmented(
            listOf("AF-C", "MANUAL"),
            if (pro.focusManual && supported) 1 else 0,
            enabled = supported,
        ) { choice ->
            onUpdate {
                it.copy(
                    pro = it.pro.copy(
                        focusManual = choice == 1 && supported,
                        focusDiopters = if (choice == 1) diopters else it.pro.focusDiopters,
                    )
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        WmReadout(
            value = if (manual) formatFocus(diopters) else "AF-C",
            caption = if (manual) String.format(Locale.US, "MANUAL FOCUS · %.2f DIOPTERS", diopters) else "CONTINUOUS AUTOFOCUS",
        )
        Spacer(Modifier.height(2.dp))
        WmLabel(
            if (supported) "NEAR LIMIT ${formatFocus(maxD)} · ${String.format(Locale.US, "%.1f", maxD)} D · TAP VIEWFINDER TO FOCUS IN AF"
            else "FIXED-FOCUS LENS · NO FOCUS ACTUATOR",
            color = WmColors.Gray, size = 8, spacing = 0.7f,
        )
        Spacer(Modifier.height(6.dp))
        WmSlider(
            value = diopters,
            onValueChange = { raw ->
                val v = raw.coerceIn(0f, maxD)
                if (abs(v - pro.focusDiopters) >= 0.005f) {
                    onUpdate { it.copy(pro = it.pro.copy(focusManual = true, focusDiopters = v)) }
                }
            },
            valueRange = 0f..max(0.2f, maxD),
            steps = 59,
            enabled = manual,
        )
        RangeLabels("∞ · FAR", if (supported) "${formatFocus(maxD)} · NEAR" else "—")
        Spacer(Modifier.height(8.dp))
        val presets = buildList {
            add("∞" to 0f)
            add("2M" to 0.5f)
            add("1M" to 1f)
            add("0.5M" to 2f)
            add("0.25M" to 4f)
            add("MACRO" to maxD)
        }.filter { it.second <= maxD + 0.001f }.distinctBy { it.first }
        PresetChips(
            presets = presets.map { (label, value) -> label to (manual && abs(diopters - value) < 0.04f) },
            onClick = { index ->
                if (supported) {
                    val value = presets[index].second
                    onUpdate { it.copy(pro = it.pro.copy(focusManual = true, focusDiopters = value)) }
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        WmNote(
            if (supported) "FOCUS IS ADDRESSED IN DIOPTERS (1 / DISTANCE IN METRES). MACRO IS THE CLOSEST THIS LENS CAN FOCUS. " +
                "IN MANUAL FOCUS, TAP-TO-FOCUS ONLY METERS AUTO EXPOSURE."
            else "THIS LENS HAS NO VARIABLE FOCUS RANGE, SO MANUAL FOCUS AND FOCUS PRESETS ARE DISABLED."
        )
    }
}

@Composable
private fun WbSheet(settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    val pro = settings.pro
    val manual = pro.wbManual
    val kelvin = pro.wbKelvin.coerceIn(2000, 10000)
    val tint = pro.wbTint.coerceIn(-50, 50)
    val tintLabel = when {
        tint > 0 -> "MAGENTA +$tint"
        tint < 0 -> "GREEN ${-tint}"
        else -> "TINT 0"
    }
    SheetFrame("COLOR · WHITE BALANCE", "WB", onClose) {
        WmSegmented(listOf("AWB", "MANUAL"), if (manual) 1 else 0) { choice ->
            onUpdate { it.copy(pro = it.pro.copy(wbManual = choice == 1)) }
        }
        Spacer(Modifier.height(16.dp))
        WmReadout(
            value = if (manual) "${kelvin}K" else "AWB",
            caption = if (manual) "DIGITAL WHITE BALANCE · $tintLabel" else "AUTO WHITE BALANCE · HARDWARE 3A",
        )
        Spacer(Modifier.height(8.dp))
        WbSwatch(kelvin, tint, Modifier.alpha(if (manual) 1f else 0.35f))
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WmLabel("TEMPERATURE", color = WmColors.Gray, size = 8, bold = true, spacing = 1.2f)
            WmLabel("${kelvin}K", color = WmColors.White, size = 9, bold = true, spacing = 0.6f)
        }
        WmSlider(
            value = kelvin.toFloat(),
            onValueChange = { raw ->
                val k = ((raw / 100f).roundToInt() * 100).coerceIn(2000, 10000)
                if (!manual || k != pro.wbKelvin) {
                    onUpdate { it.copy(pro = it.pro.copy(wbManual = true, wbKelvin = k)) }
                }
            },
            valueRange = 2000f..10000f,
            steps = 79,
            enabled = manual,
        )
        RangeLabels("2000K · COOLER", "10000K · WARMER")
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WmLabel("TINT · GREEN / MAGENTA", color = WmColors.Gray, size = 8, bold = true, spacing = 1.2f)
            WmLabel(tintLabel, color = WmColors.White, size = 9, bold = true, spacing = 0.6f)
        }
        WmSlider(
            value = tint.toFloat(),
            onValueChange = { raw ->
                val t = raw.roundToInt().coerceIn(-50, 50)
                if (!manual || t != pro.wbTint) {
                    onUpdate { it.copy(pro = it.pro.copy(wbManual = true, wbTint = t)) }
                }
            },
            valueRange = -50f..50f,
            steps = 99,
            enabled = manual,
        )
        RangeLabels("−50 · GREEN", "+50 · MAGENTA")
        Spacer(Modifier.height(10.dp))
        val presets = listOf(3200 to "TUNGSTEN", 4000 to "FLUOR", 5600 to "NEUTRAL", 6500 to "DAYLIGHT", 7500 to "SHADE")
        PresetChips(
            presets = presets.map { (k, label) -> "$label ${k}K" to (manual && kelvin == k) },
            onClick = { index ->
                val k = presets[index].first
                onUpdate { it.copy(pro = it.pro.copy(wbManual = true, wbKelvin = k, wbTint = 0)) }
            },
        )
        Spacer(Modifier.height(12.dp))
        WmNote(
            "DIGITAL WB GRADE · APPLIED TO THE PHOTO VIEWFINDER AND BAKED INTO SAVED JPEGS. HARDWARE AWB REMAINS ACTIVE " +
                "UNDERNEATH ON THIS DEVICE. VIDEO RECORDING USES NATIVE CAMERA COLOR (SWITCH TO PHOTO MODE TO GRADE)."
        )
    }
}

@Composable
private fun WbSwatch(kelvin: Int, tint: Int, modifier: Modifier = Modifier) {
    val gains = remember(kelvin, tint) { WhiteBalanceMath.gains(kelvin, tint) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(5.dp)),
    ) {
        for (i in 0 until 40) {
            val level = 0.2f + 0.8f * (i / 39f)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Color(level * gains[0], level * gains[1], level * gains[2])),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Video + capture mode sheets
// ---------------------------------------------------------------------------------------------

@Composable
private fun StabSheet(c: LensCapabilities, settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    val oisOk = c.hasOis
    val eisOk = c.hasEis
    SheetFrame("LENS · STABILIZATION", "STAB", onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WmOptionRow(
                title = "OFF",
                subtitle = "No stabilization. Raw sensor movement, widest rolling-shutter character.",
                selected = settings.stabilization == Stabilization.OFF,
                onClick = { onUpdate { it.copy(stabilization = Stabilization.OFF) } },
            )
            WmOptionRow(
                title = if (oisOk) "OIS" else "OIS · UNSUPPORTED",
                subtitle = "Optical stabilization. A floating lens element cancels handheld shake in photo and video.",
                selected = settings.stabilization == Stabilization.OIS,
                enabled = oisOk,
                onClick = { onUpdate { it.copy(stabilization = Stabilization.OIS) } },
            )
            WmOptionRow(
                title = if (oisOk && eisOk) "OIS + EIS" else "OIS + EIS · UNSUPPORTED",
                subtitle = "Optical + electronic stabilization. EIS crops and shifts frames and engages while recording video; photos stay on OIS.",
                selected = settings.stabilization == Stabilization.ACTION,
                enabled = oisOk && eisOk,
                onClick = { onUpdate { it.copy(stabilization = Stabilization.ACTION) } },
            )
        }
        Spacer(Modifier.height(12.dp))
        WmNote(
            "HARDWARE · OIS ${yn(oisOk)} · EIS ${yn(eisOk)} · ${c.hardwareLevel}. MODES ARE APPLIED LIVE THROUGH CAMERA2 " +
                "WITHOUT RESTARTING THE SESSION. ELECTRONIC STABILIZATION IS A VIDEO-ONLY FEATURE."
        )
    }
}

@Composable
private fun ResolutionSheet(settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    SheetFrame("VIDEO · CAPTURE FORMAT", "RESOLUTION", onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WmOptionRow(
                "720P · HD", "1280 × 720 · SMALLER FILES, HIGH FRAME RATES",
                settings.videoResolution == VideoResolution.HD,
                onClick = { onUpdate { it.copy(videoResolution = VideoResolution.HD) } },
            )
            WmOptionRow(
                "1080P · FHD", "1920 × 1080 · BALANCED DETAIL AND STORAGE",
                settings.videoResolution == VideoResolution.FHD,
                onClick = { onUpdate { it.copy(videoResolution = VideoResolution.FHD) } },
            )
            WmOptionRow(
                "2160P · 4K UHD", "3840 × 2160 · MAXIMUM DETAIL, LARGE FILES",
                settings.videoResolution == VideoResolution.UHD,
                onClick = { onUpdate { it.copy(videoResolution = VideoResolution.UHD) } },
            )
        }
        Spacer(Modifier.height(12.dp))
        WmNote("CHANGING RESOLUTION RESTARTS THE CAMERA SESSION. IF A RESOLUTION IS NOT OFFERED BY THIS LENS, THE RECORDER FALLS BACK TO THE CLOSEST SUPPORTED QUALITY WHEN POSSIBLE.")
    }
}

@Composable
private fun FpsSheet(settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    SheetFrame("VIDEO · MOTION", "FRAME RATE", onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WmOptionRow(
                "24 FPS", "CINEMA CADENCE · CLASSIC FILM MOTION BLUR",
                settings.videoFps == 24,
                onClick = { onUpdate { it.copy(videoFps = 24) } },
            )
            WmOptionRow(
                "30 FPS", "STANDARD · BEST COMPATIBILITY ACROSS LENSES AND MODES",
                settings.videoFps == 30,
                onClick = { onUpdate { it.copy(videoFps = 30) } },
            )
            WmOptionRow(
                "60 FPS", "SMOOTH MOTION · TYPICALLY 1080P / 720P ON THIS DEVICE",
                settings.videoFps == 60,
                onClick = { onUpdate { it.copy(videoFps = 60) } },
            )
        }
        Spacer(Modifier.height(12.dp))
        WmNote(
            "24 AND 60 FPS RESTART THE CAMERA SESSION WITH A TARGET FRAME-RATE RANGE. IF THIS LENS CANNOT MEET THE " +
                "REQUEST, THE ERROR PANEL OFFERS A ONE-TAP RETURN TO 30 FPS."
        )
    }
}

@Composable
private fun BitrateSheet(settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    val options = listOf(
        0 to "AUTO",
        30 to "30 MBPS",
        50 to "50 MBPS",
        80 to "80 MBPS",
        120 to "120 MBPS",
        160 to "160 MBPS",
    )
    SheetFrame("VIDEO · ENCODER", "BITRATE", onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (mbps, title) ->
                val sub = if (mbps == 0) "RECORDER DEFAULT · ADAPTIVE TO RESOLUTION / CODEC"
                else String.format(Locale.US, "TARGET %.1f MB/S · ABOUT %.1f GB PER 3 MIN", mbps / 8.0, mbps / 8.0 * 180 / 1024.0)
                WmOptionRow(
                    title, sub, settings.videoBitrateMbps == mbps,
                    onClick = { onUpdate { it.copy(videoBitrateMbps = mbps) } },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        WmNote(
            "BITRATE IS A TARGET PASSED TO THE HARDWARE ENCODER AND MAY BE CLAMPED TO ITS SUPPORTED RANGE. " +
                "HIGHER BITRATES PRESERVE GRAIN AND LUT-FRIENDLY TONES AT THE COST OF STORAGE. CHANGES RESTART THE SESSION."
        )
    }
}

@Composable
private fun AspectSheet(settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    SheetFrame("PHOTO · FRAMING", "ASPECT RATIO", onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WmOptionRow(
                "4:3 · FULL SENSOR", "NATIVE SENSOR SHAPE · MAXIMUM PIXELS AND FIELD OF VIEW",
                settings.photoAspect == PhotoAspect.RATIO_4_3,
                onClick = { onUpdate { it.copy(photoAspect = PhotoAspect.RATIO_4_3) } },
            )
            WmOptionRow(
                "16:9 · WIDESCREEN", "VERTICAL CROP OF THE SENSOR · PHONE / CINEMA FRAMING",
                settings.photoAspect == PhotoAspect.RATIO_16_9,
                onClick = { onUpdate { it.copy(photoAspect = PhotoAspect.RATIO_16_9) } },
            )
        }
        Spacer(Modifier.height(12.dp))
        WmNote("CHANGES THE SAVED PHOTO SHAPE AND RESTARTS THE CAMERA SESSION. THE VIEWFINDER ALWAYS SHOWS THE TRUE CAPTURE FRAME.")
    }
}

@Composable
private fun FlashSheet(c: LensCapabilities, settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    SheetFrame("PHOTO · LIGHT", "FLASH", onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WmOptionRow(
                "OFF", "FLASH DISABLED", settings.flash == FlashModeSetting.OFF,
                enabled = c.hasFlash,
                onClick = { onUpdate { it.copy(flash = FlashModeSetting.OFF) } },
            )
            WmOptionRow(
                "AUTO", "FLASH ONLY WHEN THE SCENE IS DARK", settings.flash == FlashModeSetting.AUTO,
                enabled = c.hasFlash,
                onClick = { onUpdate { it.copy(flash = FlashModeSetting.AUTO) } },
            )
            WmOptionRow(
                "ON", "FLASH FIRES ON EVERY PHOTO", settings.flash == FlashModeSetting.ON,
                enabled = c.hasFlash,
                onClick = { onUpdate { it.copy(flash = FlashModeSetting.ON) } },
            )
        }
        Spacer(Modifier.height(12.dp))
        WmNote(
            if (!c.hasFlash) "THIS LENS HAS NO FLASH UNIT. SWITCH TO THE REAR CAMERA TO USE THE FLASH."
            else "FLASH EXPOSURE IS METERED BY THE DEVICE. IN VIDEO MODE THE SAME FLASH LED IS USED AS A CONTINUOUS TORCH."
        )
    }
}

@Composable
private fun TimerSheet(settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    SheetFrame("PHOTO · RELEASE", "SELF TIMER", onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WmOptionRow("OFF", "SHUTTER FIRES IMMEDIATELY", settings.timer == TimerDelay.OFF, onClick = { onUpdate { it.copy(timer = TimerDelay.OFF) } })
            WmOptionRow("3 SECONDS", "THREE-SECOND COUNTDOWN ON EVERY PHOTO", settings.timer == TimerDelay.S3, onClick = { onUpdate { it.copy(timer = TimerDelay.S3) } })
            WmOptionRow("10 SECONDS", "TEN-SECOND COUNTDOWN FOR TRIPOD / GROUP SHOTS", settings.timer == TimerDelay.S10, onClick = { onUpdate { it.copy(timer = TimerDelay.S10) } })
        }
        Spacer(Modifier.height(12.dp))
        WmNote("TAP THE SHUTTER ONCE TO START THE COUNTDOWN AND AGAIN TO CANCEL. THE PHOTO IS CAPTURED AUTOMATICALLY AT ZERO.")
    }
}

@Composable
private fun GridSheet(settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    SheetFrame("OVERLAY · COMPOSITION", "GRID", onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GridMode.values().forEach { mode ->
                val title = when (mode) {
                    GridMode.OFF -> "OFF"
                    GridMode.THIRDS -> "RULE OF THIRDS"
                    GridMode.CENTER -> "CENTER CROSSHAIR"
                    GridMode.GOLDEN -> "GOLDEN RATIO"
                }
                val sub = when (mode) {
                    GridMode.OFF -> "CLEAN VIEWFINDER"
                    GridMode.THIRDS -> "3 × 3 GRID · CLASSIC BALANCED COMPOSITION"
                    GridMode.CENTER -> "SHORT CENTER TICKS FOR SYMMETRICAL FRAMING"
                    GridMode.GOLDEN -> "LINES AT 38.2% AND 61.8% · PHI GRID"
                }
                WmOptionRow(title, sub, settings.grid == mode, onClick = { onUpdate { it.copy(grid = mode) } })
            }
        }
        Spacer(Modifier.height(12.dp))
        WmNote("VIEWFINDER OVERLAY ONLY · NEVER BURNED INTO PHOTOS OR VIDEOS.")
    }
}

@Composable
private fun GuideSheet(settings: AppSettings, onClose: () -> Unit, onUpdate: SettingsUpdate) {
    SheetFrame("OVERLAY · ASPECT MASK", "GUIDES", onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GuideMode.values().forEach { mode ->
                val sub = when (mode) {
                    GuideMode.NONE -> "NO MASK · FULL CAPTURE AREA"
                    GuideMode.SCOPE_2_39 -> "ANAMORPHIC SCOPE · MATTE TOP AND BOTTOM"
                    GuideMode.FLAT_1_85 -> "FLAT CINEMA · MATTE TOP AND BOTTOM"
                    GuideMode.SQUARE -> "SQUARE SOCIAL POST · MATTE SIDES"
                    GuideMode.SOCIAL_4_5 -> "PORTRAIT SOCIAL · MATTE SIDES"
                    GuideMode.VERTICAL_9_16 -> "VERTICAL VIDEO · MATTE SIDES"
                }
                WmOptionRow(mode.label, sub, settings.guide == mode, onClick = { onUpdate { it.copy(guide = mode) } })
            }
        }
        Spacer(Modifier.height(12.dp))
        WmNote("ASPECT GUIDES MATTE THE VIEWFINDER SO YOU CAN COMPOSE FOR CROPPED DELIVERY. FILES ALWAYS KEEP THE FULL CAPTURE FRAME.")
    }
}

// ---------------------------------------------------------------------------------------------
// LUT manager
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LutSheetContent(
    settings: AppSettings,
    luts: List<Lut3D>,
    activeLut: Lut3D?,
    lutError: String?,
    onClose: () -> Unit,
    onUpdate: SettingsUpdate,
    onImport: () -> Unit,
    onSelect: (Lut3D) -> Unit,
    onDelete: (Lut3D) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                WmLabel("COLOR · LOOK LIBRARY", color = WmColors.Dim, size = 8, spacing = 2f)
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "LUTS",
                    color = WmColors.White,
                    fontFamily = WmFonts.Doto,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    letterSpacing = 0.8.sp,
                )
            }
            WmRoundIconButton(WmIcon.Close, onClose, size = 38.dp, iconSize = 15.dp)
        }
        Spacer(Modifier.height(8.dp))
        WmToggleRow(
            title = "LUT GRADING",
            subtitle = "PHOTO ONLY · LIVE VIEWFINDER GRADE + BAKED INTO SAVED JPEG",
            checked = settings.lutEnabled && activeLut != null,
            enabled = activeLut != null,
            onCheckedChange = { on -> onUpdate { it.copy(lutEnabled = on) } },
        )
        Spacer(Modifier.height(4.dp))

        if (luts.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, WmColors.Line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val shades = listOf(0.12f, 0.32f, 0.55f, 0.78f, 1f)
                    shades.forEach { v ->
                        Box(
                            Modifier
                                .size(10.dp)
                                .background(Color(v * 0.95f, v * 0.95f, v * 0.93f), RoundedCornerShape(2.dp)),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                WmLabel("NO LOOKS INSTALLED", color = WmColors.White, size = 10, bold = true, spacing = 2f)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Import an Adobe .cube 3D LUT to grade the photo viewfinder in real time and bake the look into every captured JPEG.",
                    color = WmColors.Gray,
                    fontFamily = WmFonts.Grotesk,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            WmLabel("LOOK LIBRARY · ${luts.size}", color = WmColors.Dim, size = 8, spacing = 1.6f)
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 252.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(luts, key = { it.id }) { lut ->
                    val selected = lut.id == settings.selectedLutId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (selected) WmColors.Surface2 else WmColors.Black)
                            .border(1.dp, if (selected) WmColors.White else WmColors.Line, RoundedCornerShape(13.dp))
                            .clickable { onSelect(lut) }
                            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selected) {
                            WmDot(WmColors.Red, 5.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = lut.title.uppercase(Locale.US).take(26),
                                color = WmColors.White,
                                fontFamily = WmFonts.Mono,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(3.dp))
                            WmLabel(
                                "${lut.size}³ · ${lut.size * lut.size * lut.size} PTS · ${lut.fileName.takeLast(22)}",
                                color = WmColors.Gray, size = 8, spacing = 0.5f,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { onDelete(lut) },
                            contentAlignment = Alignment.Center,
                        ) {
                            WmIconView(WmIcon.Trash, Modifier.size(16.dp), WmColors.Gray)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (activeLut != null) {
                val intensity = settings.lutIntensity.coerceIn(0f, 1f)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WmLabel("LOOK PREVIEW", color = WmColors.Gray, size = 8, bold = true, spacing = 1.4f)
                    WmLabel(activeLut.title.uppercase(Locale.US).take(20), color = WmColors.White70, size = 8, spacing = 0.8f)
                }
                Spacer(Modifier.height(6.dp))
                LutSwatch(activeLut, intensity, Modifier.alpha(if (settings.lutEnabled) 1f else 0.35f))
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WmLabel("INTENSITY", color = WmColors.Gray, size = 8, bold = true, spacing = 1.4f)
                    WmLabel("${(intensity * 100).roundToInt()}%", color = WmColors.White, size = 9, bold = true, spacing = 0.6f)
                }
                WmSlider(
                    value = intensity * 100f,
                    onValueChange = { raw ->
                        val v = raw.roundToInt().coerceIn(0, 100)
                        if (v != (intensity * 100).roundToInt()) {
                            onUpdate { it.copy(lutIntensity = v / 100f) }
                        }
                    },
                    valueRange = 0f..100f,
                    steps = 99,
                    enabled = settings.lutEnabled,
                )
                RangeLabels("0% · ORIGINAL", "100% · FULL LOOK")
            }
        }

        if (lutError != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "IMPORT FAILED · $lutError",
                color = WmColors.Red,
                fontFamily = WmFonts.Mono,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                lineHeight = 13.sp,
                letterSpacing = 0.4.sp,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WmButton(
                text = "IMPORT .CUBE",
                onClick = onImport,
                modifier = Modifier.weight(1f),
                icon = WmIcon.Import,
            )
            if (activeLut != null) {
                Spacer(Modifier.width(10.dp))
                WmButton(
                    text = "DESELECT",
                    onClick = { onUpdate { it.copy(selectedLutId = null) } },
                    primary = false,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        WmNote(
            "ADOBE CUBE 3D LUTS · 2³ TO 65³ · MAX 12 MB · PARSED ON DEVICE AND STORED PRIVATELY. " +
                "1D LUTS AND ENCRYPTED .CUBE FILES ARE NOT SUPPORTED. PHOTO MODE BAKES THE LOOK INTO THE SAVED JPEG; " +
                "VIDEO STAYS NATIVE CAMERA COLOR."
        )
    }
}

/** Before / after gradient computed from the LUT so the selected look can be judged in the sheet. */
@Composable
private fun LutSwatch(lut: Lut3D, intensity: Float, modifier: Modifier = Modifier) {
    val bars by produceState(initialValue = emptyList<Pair<Int, Int>>(), lut.id, intensity) {
        value = withContext(Dispatchers.Default) {
            val n = 36
            (0 until n).map { i ->
                val t = i / (n - 1f)
                val g = (t * 255f + 0.5f).toInt().coerceIn(0, 255)
                val src = (0xFF shl 24) or (g shl 16) or (g shl 8) or g
                val out = lut.lookup(t, t, t)
                fun ch(c: Float): Int {
                    val v = (t + (c.coerceIn(0f, 1f) - t) * intensity).coerceIn(0f, 1f)
                    return (v * 255f + 0.5f).toInt().coerceIn(0, 255)
                }
                val dst = (0xFF shl 24) or (ch(out[0]) shl 16) or (ch(out[1]) shl 8) or ch(out[2])
                src to dst
            }
        }
    }
    Column(modifier.fillMaxWidth()) {
        WmLabel("ORIGINAL", color = WmColors.Dim, size = 7, spacing = 1.1f)
        Spacer(Modifier.height(3.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) {
            bars.forEach { (src, _) ->
                Box(Modifier.weight(1f).fillMaxHeight().background(Color(src)))
            }
        }
        Spacer(Modifier.height(7.dp))
        WmLabel("GRADED", color = WmColors.Dim, size = 7, spacing = 1.1f)
        Spacer(Modifier.height(3.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(4.dp)),
        ) {
            bars.forEach { (_, dst) ->
                Box(Modifier.weight(1f).fillMaxHeight().background(Color(dst)))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Device + app menu
// ---------------------------------------------------------------------------------------------

@Composable
private fun MenuSheetContent(
    settings: AppSettings,
    caps: LensCapabilities?,
    luts: List<Lut3D>,
    hasMic: Boolean,
    onClose: () -> Unit,
    onUpdate: SettingsUpdate,
    onRequestMic: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onReset: () -> Unit,
) {
    SheetFrame("WHITE MAGIC CAMERA", "MENU", onClose) {
        WmSectionLabel("OVERLAYS")
        WmToggleRow(
            title = "HISTOGRAM",
            subtitle = "LIVE LUMA HISTOGRAM FROM IMAGE ANALYSIS · REBINDS THE CAMERA",
            checked = settings.histogram,
            onCheckedChange = { on -> onUpdate { it.copy(histogram = on) } },
        )
        WmToggleRow(
            title = "LEVEL",
            subtitle = "HORIZON INDICATOR FROM THE ACCELEROMETER · TURNS RED WHEN LEVEL",
            checked = settings.level,
            onCheckedChange = { on -> onUpdate { it.copy(level = on) } },
        )
        Spacer(Modifier.height(8.dp))
        WmSectionLabel("RECORDING")
        WmToggleRow(
            title = "RECORD AUDIO",
            subtitle = if (hasMic) "MICROPHONE TRACK MUXED INTO RECORDED MP4"
            else "MICROPHONE PERMISSION NOT GRANTED · TAP TO REQUEST",
            checked = settings.audioEnabled && hasMic,
            onCheckedChange = { on ->
                if (on && !hasMic) onRequestMic() else onUpdate { it.copy(audioEnabled = on) }
            },
        )
        Spacer(Modifier.height(8.dp))
        WmSectionLabel("DEVICE")
        Spacer(Modifier.height(8.dp))
        val rows = buildList {
            add("DEVICE" to "${Build.MANUFACTURER.uppercase(Locale.US)} ${Build.MODEL} · ${Build.DEVICE.uppercase(Locale.US)} · ANDROID ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            if (caps != null) {
                add("LENS" to String.format(Locale.US, "%.0fMM EQ · %s · %.1fMM PHYSICAL · %s", caps.equivalentMm, caps.apertureLabel, caps.focalLengthMm, caps.hardwareLevel))
                add("SENSOR" to String.format(Locale.US, "%.1f MP · ISO %d–%d · SHUTTER %s–%s", caps.megapixels, caps.isoMin, caps.isoMax, formatShutter(caps.exposureMinNs), formatShutter(caps.exposureMaxNs)))
                add("FOCUS" to if (caps.focusMaxDiopters > 0f) "AF + MANUAL · NEAR ${formatFocus(caps.focusMaxDiopters)} (${String.format(Locale.US, "%.1f", caps.focusMaxDiopters)} D)" else "FIXED FOCUS")
                add("STABILIZATION" to "OIS ${yn(caps.hasOis)} · EIS ${yn(caps.hasEis)} · FLASH ${yn(caps.hasFlash)}")
                add("ZOOM" to String.format(Locale.US, "%.1f× – %.1f× DIGITAL", caps.minZoom, caps.maxZoom))
                add("CAMERA ID" to "ID ${caps.cameraId}" + if (caps.physicalIds.isNotEmpty()) " · PHYSICAL ${caps.physicalIds.joinToString(" + ")}" else "")
                add("CONTROLS" to "MANUAL SENSOR ${yn(caps.supportsManualSensor)} · MANUAL POST-PROCESSING ${yn(caps.supportsManualPostProcessing)}")
            }
            add("LUT LIBRARY" to "${luts.size} STORED · APP-PRIVATE STORAGE")
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(WmColors.Surface)
                .border(1.dp, WmColors.LineSoft, RoundedCornerShape(13.dp))
                .padding(horizontal = 13.dp, vertical = 4.dp),
        ) {
            rows.forEachIndexed { index, (key, value) ->
                if (index > 0) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(WmColors.LineSoft))
                }
                Column(Modifier.padding(vertical = 9.dp)) {
                    WmLabel(key, color = WmColors.Dim, size = 7.5f.toInt(), spacing = 1.4f)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = value,
                        color = WmColors.White86,
                        fontFamily = WmFonts.Mono,
                        fontSize = 9.5.sp,
                        lineHeight = 14.sp,
                        letterSpacing = 0.2.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            WmLabel("CAMERA ACCESS", color = WmColors.Dim, size = 8, spacing = 1.2f)
            Spacer(Modifier.width(8.dp))
            WmLabel("GRANTED", color = WmColors.Green, size = 8, bold = true, spacing = 1f)
            Spacer(Modifier.width(14.dp))
            WmLabel("MICROPHONE", color = WmColors.Dim, size = 8, spacing = 1.2f)
            Spacer(Modifier.width(8.dp))
            WmLabel(if (hasMic) "GRANTED" else "DENIED", color = if (hasMic) WmColors.Green else WmColors.Red, size = 8, bold = true, spacing = 1f)
        }
        Spacer(Modifier.height(10.dp))
        WmButton(
            text = "OPEN APP SETTINGS",
            onClick = onOpenAppSettings,
            modifier = Modifier.fillMaxWidth(),
            primary = false,
            icon = WmIcon.External,
        )
        Spacer(Modifier.height(14.dp))
        WmSectionLabel("ABOUT")
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Professional settings camera for free use, re-engineering and make it better.",
            color = WmColors.White,
            fontFamily = WmFonts.Grotesk,
            fontSize = 15.sp,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(5.dp))
        WmLabel("WHITE MAGIC CAMERA · VERSION 1.0.0 · OPEN FOR RE-ENGINEERING · BUILT WITH CAMERAX", color = WmColors.Dim, size = 8, spacing = 1f)
        Spacer(Modifier.height(14.dp))
        WmButton(
            text = "RESET ALL CAMERA SETTINGS",
            onClick = onReset,
            modifier = Modifier.fillMaxWidth(),
            primary = false,
            destructive = true,
            icon = WmIcon.Flip,
        )
        Spacer(Modifier.height(6.dp))
        WmLabel("RESETS MODES, MANUAL VALUES AND LUT SELECTION. IMPORTED LUT FILES STAY ON DEVICE.", color = WmColors.Dim, size = 7.5f.toInt(), spacing = 0.8f)
    }
}

private fun yn(value: Boolean): String = if (value) "YES" else "NO"

private val LensCapabilities.equivalentMmLabel: String
    get() = "${equivalentMm.roundToInt()}MM EQUIVALENT · ${String.format(Locale.US, "%.1f", megapixels)} MP"
