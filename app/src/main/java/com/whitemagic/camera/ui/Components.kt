package com.whitemagic.camera.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Tiny uppercase monospace label used across the HUD and sheets. */
@Composable
fun WmLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = WmColors.Gray,
    size: Int = 9,
    bold: Boolean = false,
    spacing: Float = 1.4f,
    align: TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontFamily = WmFonts.Mono,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontSize = size.sp,
        letterSpacing = spacing.sp,
        lineHeight = (size + 4).sp,
        textAlign = align,
        maxLines = 2,
    )
}

/** Small square technical marker (dot-matrix motif). */
@Composable
fun WmDot(color: Color = WmColors.Red, size: Dp = 5.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(color, CircleShape))
}

/** Outlined quick-access chip: tiny key over value. Highlights white when non-default. */
@Composable
fun WmChip(
    label: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) WmColors.White10 else WmColors.Black)
            .border(1.dp, if (active) WmColors.White else WmColors.Line, RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            WmLabel(label, color = WmColors.Dim, size = 7, spacing = 1.1f)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (accent || active) {
                    WmDot(if (accent) WmColors.Red else WmColors.White, 4.dp)
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = value,
                    color = if (active) WmColors.White else WmColors.White70,
                    fontFamily = WmFonts.Mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Parameter tile in the pro control deck. */
@Composable
fun WmTile(
    label: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    badge: String? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .width(86.dp)
            .height(72.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (active) WmColors.Surface2 else WmColors.Black)
            .border(1.dp, if (active) WmColors.White45 else WmColors.Line, RoundedCornerShape(13.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            WmLabel(label, color = WmColors.Gray, size = 8, spacing = 1.2f)
            if (accent) WmDot(WmColors.Red, 5.dp)
        }
        Column {
            Text(
                text = value,
                color = WmColors.White,
                fontFamily = WmFonts.Mono,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 0.2.sp,
                maxLines = 1,
            )
            if (badge != null) {
                WmLabel(badge, color = WmColors.Dim, size = 7, spacing = 0.8f)
            }
        }
    }
}

/** Full-width two-or-more option switch (AUTO / MANUAL, etc.). */
@Composable
fun WmSegmented(
    options: List<String>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(WmColors.Black)
            .border(1.dp, WmColors.Line, RoundedCornerShape(12.dp))
            .padding(3.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) WmColors.White else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option,
                    color = if (selected) WmColors.Black else WmColors.White70,
                    fontFamily = WmFonts.Mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                )
            }
        }
    }
}

/** Selectable row with title, description and radio-style marker. */
@Composable
fun WmOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(13.dp))
            .background(if (selected) WmColors.Surface2 else WmColors.Black)
            .border(1.dp, if (selected) WmColors.White else WmColors.Line, RoundedCornerShape(13.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected) {
                    WmDot(WmColors.Red, 5.dp)
                    Spacer(Modifier.width(7.dp))
                }
                Text(
                    text = title,
                    color = WmColors.White,
                    fontFamily = WmFonts.Mono,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    letterSpacing = 0.8.sp,
                )
            }
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    color = WmColors.Gray,
                    fontFamily = WmFonts.Grotesk,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(18.dp)
                .border(1.5.dp, if (selected) WmColors.White else WmColors.Dim, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) WmDot(WmColors.Red, 8.dp)
        }
    }
}

/** Row with a custom switch; the whole row is tappable. */
@Composable
fun WmToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(13.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 9.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = WmColors.White,
                fontFamily = WmFonts.Mono,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 0.9.sp,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    color = WmColors.Gray,
                    fontFamily = WmFonts.Grotesk,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(if (checked) WmColors.White else WmColors.Black)
                .border(1.dp, if (checked) WmColors.White else WmColors.Dim, RoundedCornerShape(100.dp))
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .background(if (checked) WmColors.Black else WmColors.Dim, CircleShape),
            )
        }
    }
}

/** Slider tinted to the monochrome palette. */
@Composable
fun WmSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        colors = SliderDefaults.colors(
            thumbColor = WmColors.White,
            activeTrackColor = WmColors.White,
            inactiveTrackColor = WmColors.Line,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
            disabledThumbColor = WmColors.Dim,
            disabledActiveTrackColor = WmColors.Dim,
            disabledInactiveTrackColor = WmColors.LineSoft,
        ),
    )
}

/** Big dot-matrix readout used at the top of control sheets. */
@Composable
fun WmReadout(
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    valueSize: Int = 44,
    valueColor: Color = WmColors.White,
) {
    Column(modifier) {
        WmLabel(caption, color = WmColors.Gray, size = 8.5f.toInt(), spacing = 1.6f)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            color = valueColor,
            fontFamily = WmFonts.Doto,
            fontWeight = FontWeight.Bold,
            fontSize = valueSize.sp,
            lineHeight = (valueSize + 6).sp,
            letterSpacing = 1.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun WmNote(text: String, modifier: Modifier = Modifier, color: Color = WmColors.Gray) {
    Text(
        text = text,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(WmColors.Surface)
            .border(1.dp, WmColors.LineSoft, RoundedCornerShape(11.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        color = color,
        fontFamily = WmFonts.Mono,
        fontSize = 9.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
    )
}

@Composable
fun WmButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    icon: WmIcon? = null,
    destructive: Boolean = false,
) {
    val bg = when {
        !primary -> WmColors.Black
        destructive -> WmColors.Red
        else -> WmColors.White
    }
    val fg = when {
        !primary -> if (destructive) WmColors.Red else WmColors.White
        else -> if (destructive) WmColors.White else WmColors.Black
    }
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.35f)
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(
                1.dp,
                when {
                    !primary && destructive -> WmColors.Red.copy(alpha = 0.6f)
                    !primary -> WmColors.Line
                    else -> Color.Transparent
                },
                RoundedCornerShape(12.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            WmIconView(icon, Modifier.size(16.dp), fg)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = fg,
            fontFamily = WmFonts.Mono,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp,
            letterSpacing = 1.3.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun WmSectionLabel(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        WmLabel(text, color = WmColors.Dim, size = 8, spacing = 1.8f)
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(WmColors.LineSoft),
        )
    }
}

@Composable
fun WmRoundIconButton(
    icon: WmIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp,
    enabled: Boolean = true,
    bordered: Boolean = true,
    tint: Color = WmColors.White,
    onClickLabel: String? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.35f)
            .clip(CircleShape)
            .background(WmColors.Black)
            .then(if (bordered) Modifier.border(BorderStroke(1.dp, WmColors.Line), CircleShape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        WmIconView(icon, Modifier.size(iconSize), tint)
    }
}
