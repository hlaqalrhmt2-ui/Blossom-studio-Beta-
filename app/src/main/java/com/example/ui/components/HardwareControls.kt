package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hardware-style vertical-drag rotary knob with glowing arc indicator.
 */
@Composable
fun RotaryKnob(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    accentColor: Color = LocalStudioPalette.current.accent,
    bipolar: Boolean = false
) {
    val palette = LocalStudioPalette.current
    val currentVal by rememberUpdatedState(value)
    val onChange by rememberUpdatedState(onValueChange)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(size)
                .pointerInput(bipolar) {
                    detectVerticalDragGestures { _, dragAmount ->
                        val delta = -dragAmount / 140f
                        onChange((currentVal + delta).coerceIn(0f, 1f))
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                val strokeW = 3.dp.toPx()
                val arcSize = Size(this.size.width - strokeW, this.size.height - strokeW)
                val topLeft = Offset(strokeW / 2f, strokeW / 2f)

                // Recessed arc track
                drawArc(
                    color = palette.recessed,
                    startAngle = 135f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )

                // Active arc
                if (bipolar) {
                    val sweep = (currentVal - 0.5f) * 270f
                    drawArc(
                        color = accentColor,
                        startAngle = 270f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                } else {
                    drawArc(
                        color = accentColor,
                        startAngle = 135f,
                        sweepAngle = 270f * currentVal.coerceIn(0f, 1f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                }

                // Brushed hardware cap
                val radius = this.size.minDimension * 0.36f
                drawCircle(
                    brush = Brush.verticalGradient(
                        listOf(palette.borderLight, palette.panel, palette.recessed)
                    ),
                    radius = radius,
                    center = center
                )
                drawCircle(
                    color = palette.border,
                    radius = radius,
                    center = center,
                    style = Stroke(1.dp.toPx())
                )

                // Pointer line
                val angleDeg = 135f + 270f * currentVal.coerceIn(0f, 1f)
                val angleRad = angleDeg * (PI / 180.0)
                val pStart = Offset(
                    center.x + (cos(angleRad) * radius * 0.2f).toFloat(),
                    center.y + (sin(angleRad) * radius * 0.2f).toFloat()
                )
                val pEnd = Offset(
                    center.x + (cos(angleRad) * radius * 0.92f).toFloat(),
                    center.y + (sin(angleRad) * radius * 0.92f).toFloat()
                )
                drawLine(
                    color = accentColor,
                    start = pStart,
                    end = pEnd,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Tactile vertical console fader with recessed track, tick marks, and metallic cap.
 */
@Composable
fun VerticalStudioFader(
    value: Float, // 0..1.25
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    maxValue: Float = 1.25f,
    accentColor: Color = LocalStudioPalette.current.accent
) {
    val palette = LocalStudioPalette.current
    val currentVal by rememberUpdatedState(value)
    val onChange by rememberUpdatedState(onValueChange)
    val norm = (currentVal / maxValue).coerceIn(0f, 1f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(48.dp)
            .pointerInput(maxValue) {
                detectVerticalDragGestures { _, dragAmount ->
                    val h = size.height.coerceAtLeast(80).toFloat()
                    val delta = (-dragAmount / h) * maxValue
                    onChange((currentVal + delta).coerceIn(0f, maxValue))
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(vertical = 8.dp)) {
            val cx = size.width / 2f
            val trackH = size.height - 16.dp.toPx()
            val topY = 8.dp.toPx()

            // Console scale ticks
            for (i in 0..10) {
                val y = topY + (trackH * i / 10f)
                val major = i == 0 || i == 2 || i == 5 || i == 10
                val tickLen = if (major) 9.dp.toPx() else 5.dp.toPx()
                val tickColor = if (i == 2) accentColor else palette.borderLight
                drawLine(tickColor, Offset(cx - 12.dp.toPx() - tickLen, y), Offset(cx - 10.dp.toPx(), y), if (major) 1.5.dp.toPx() else 1.dp.toPx())
                drawLine(tickColor, Offset(cx + 10.dp.toPx(), y), Offset(cx + 12.dp.toPx() + tickLen, y), if (major) 1.5.dp.toPx() else 1.dp.toPx())
            }

            // Recessed slot
            drawRoundRect(
                color = palette.recessed,
                topLeft = Offset(cx - 3.dp.toPx(), topY),
                size = Size(6.dp.toPx(), trackH),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
            // Active fill below cap
            val capY = topY + (1f - norm) * trackH
            drawRoundRect(
                color = accentColor.copy(alpha = 0.65f),
                topLeft = Offset(cx - 2.dp.toPx(), capY),
                size = Size(4.dp.toPx(), (topY + trackH - capY).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(2.dp.toPx())
            )

            // Brushed metallic fader cap
            val capW = 30.dp.toPx()
            val capH = 16.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(Color(0xFF5A6170), Color(0xFF2D313A), Color(0xFF1E2128))
                ),
                topLeft = Offset(cx - capW / 2f, capY - capH / 2f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
            drawRoundRect(
                color = palette.borderLight,
                topLeft = Offset(cx - capW / 2f, capY - capH / 2f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(3.dp.toPx()),
                style = Stroke(1.dp.toPx())
            )
            // Center stripe
            drawLine(
                color = accentColor,
                start = Offset(cx - capW * 0.36f, capY),
                end = Offset(cx + capW * 0.36f, capY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Multi-segment LED peak meter (Green -> Amber -> Red).
 */
@Composable
fun LedVuMeter(
    level: Float,
    modifier: Modifier = Modifier,
    segments: Int = 14
) {
    val palette = LocalStudioPalette.current
    val clamped = level.coerceIn(0f, 1.1f)
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .background(palette.recessed)
            .border(0.5.dp, palette.border, RoundedCornerShape(3.dp))
            .padding(2.dp)
    ) {
        val gap = 1.8.dp.toPx()
        val segH = ((size.height - gap * (segments - 1)) / segments).coerceAtLeast(1f)
        for (i in 0 until segments) {
            val ratio = (i + 1).toFloat() / segments
            val y = size.height - (i + 1) * segH - i * gap
            val lit = clamped >= (ratio * 0.92f)
            val color = when {
                ratio > 0.85f -> palette.ledRed
                ratio > 0.65f -> palette.ledAmber
                else -> palette.ledGreen
            }
            drawRoundRect(
                color = if (lit) color else color.copy(alpha = 0.14f),
                topLeft = Offset(0f, y),
                size = Size(size.width, segH),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
        }
    }
}

/**
 * Live audio oscilloscope rendered from DSP AudioEngine output buffer.
 */
@Composable
fun LiveOscilloscope(
    samples: FloatArray,
    modifier: Modifier = Modifier,
    accentColor: Color = LocalStudioPalette.current.accent
) {
    val palette = LocalStudioPalette.current
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(palette.recessed)
            .border(1.dp, palette.border, RoundedCornerShape(4.dp))
    ) {
        val midY = size.height / 2f
        drawLine(palette.border.copy(alpha = 0.5f), Offset(0f, midY), Offset(size.width, midY), 1.dp.toPx())
        if (samples.isEmpty()) return@Canvas
        val path = Path()
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        samples.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = midY - (v.coerceIn(-1f, 1f) * midY * 0.85f)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = accentColor, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun LcdReadout(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = LocalStudioPalette.current.accentBright
) {
    val palette = LocalStudioPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(palette.recessed)
            .border(1.dp, palette.border, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, letterSpacing = 0.8.sp),
            color = palette.textMuted,
            maxLines = 1
        )
        Text(
            text = value,
            style = StudioMonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1
        )
    }
}

@Composable
fun HardwarePillToggle(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = LocalStudioPalette.current.accent
) {
    val palette = LocalStudioPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(34.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) activeColor.copy(alpha = 0.22f) else palette.panelAlt)
            .border(1.dp, if (active) activeColor else palette.border, RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (active) activeColor else palette.textMuted.copy(alpha = 0.45f))
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (active) activeColor else palette.textSecondary,
                maxLines = 1
            )
        }
    }
}
