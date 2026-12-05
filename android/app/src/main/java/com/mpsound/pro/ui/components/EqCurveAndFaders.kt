package com.mpsound.pro.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mpsound.pro.model.EqBandDefinitions
import com.mpsound.pro.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Interactive real-time EQ Frequency Response Curve overlaid on vertical band faders.
 */
@Composable
fun EqCurveAndFaders(
    isTenBand: Boolean,
    eqEnabled: Boolean,
    gainsDb: List<Float>,
    bassBoostEnabled: Boolean,
    bassBoostFreqHz: Int,
    bassBoostGainDb: Float,
    onBandGainChange: (Int, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val freqs = if (isTenBand) EqBandDefinitions.BANDS_10_HZ else EqBandDefinitions.BANDS_5_HZ
    val labels = if (isTenBand) EqBandDefinitions.BANDS_10_LABELS else EqBandDefinitions.BANDS_5_LABELS

    Column(modifier = modifier.fillMaxWidth()) {
        // Real-time Frequency Response Curve header graph
        FrequencyResponseGraph(
            freqsHz = freqs,
            gainsDb = gainsDb,
            eqEnabled = eqEnabled,
            bassBoostEnabled = bassBoostEnabled,
            bassBoostFreqHz = bassBoostFreqHz,
            bassBoostGainDb = bassBoostGainDb,
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Vertical Band Faders Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(188.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            gainsDb.forEachIndexed { index, gain ->
                VerticalBandFader(
                    label = labels.getOrElse(index) { "" },
                    gainDb = gain,
                    enabled = eqEnabled,
                    onGainChange = { newGain -> onBandGainChange(index, newGain) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun FrequencyResponseGraph(
    freqsHz: List<Float>,
    gainsDb: List<Float>,
    eqEnabled: Boolean,
    bassBoostEnabled: Boolean,
    bassBoostFreqHz: Int,
    bassBoostGainDb: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        val maxDb = 18f

        // Subtle horizontal dB gridlines (+12, 0, -12 dB)
        listOf(-12f, 0f, 12f).forEach { db ->
            val y = midY - (db / maxDb) * (h * 0.44f)
            drawLine(
                color = if (db == 0f) StudioColors.Border.copy(alpha = 0.55f) else StudioColors.Border.copy(alpha = 0.25f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = if (db == 0f) 1.5f else 1f
            )
        }

        val samples = 96
        val minLog = ln(20f)
        val maxLog = ln(20000f)
        val linePath = Path()
        val fillPath = Path()

        for (i in 0..samples) {
            val t = i.toFloat() / samples
            val freq = kotlin.math.exp(minLog + t * (maxLog - minLog))
            var totalDb = 0f

            if (eqEnabled) {
                for (b in freqsHz.indices) {
                    val g = gainsDb.getOrElse(b) { 0f }
                    if (g != 0f) {
                        val octaves = ln(freq / freqsHz[b]) / ln(2f)
                        val bell = 1f / (1f + (octaves / 0.65f).pow(2))
                        totalDb += g * bell
                    }
                }
            }
            if (bassBoostEnabled && bassBoostGainDb > 0f) {
                val ratio = (freq / bassBoostFreqHz.coerceAtLeast(10).toFloat()).pow(2)
                val lowShelf = 1f / (1f + ratio)
                totalDb += bassBoostGainDb * lowShelf
            }

            val clampedDb = totalDb.coerceIn(-maxDb, maxDb)
            val x = t * w
            val y = midY - (clampedDb / maxDb) * (h * 0.44f)
            if (i == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, midY)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, midY)
        fillPath.close()

        val activeColor = if (eqEnabled || bassBoostEnabled) StudioColors.Cyan else StudioColors.TextSecondary
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    activeColor.copy(alpha = 0.30f),
                    StudioColors.Violet.copy(alpha = 0.08f),
                    Color.Transparent
                )
            )
        )
        drawPath(
            path = linePath,
            color = activeColor,
            style = Stroke(width = 3f, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun VerticalBandFader(
    label: String,
    gainDb: Float,
    enabled: Boolean,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var trackHeightPx by remember { mutableFloatStateOf(1f) }

    fun yToGain(y: Float): Float {
        val norm = 1f - (y / trackHeightPx).coerceIn(0f, 1f)
        val raw = -15f + norm * 30f
        return (raw * 2f).roundToInt() / 2f
    }

    Column(
        modifier = modifier.padding(horizontal = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = String.format(Locale.US, "%+.1f", gainDb),
            color = if (enabled) StudioColors.TextPrimary else StudioColors.TextSecondary,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .width(28.dp)
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(enabled) {
                    detectTapGestures(
                        onDoubleTap = { onGainChange(0f) },
                        onTap = { offset -> onGainChange(yToGain(offset.y)) }
                    )
                }
                .pointerInput(enabled) {
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        onGainChange(yToGain(change.position.y))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = size.width / 2f
                val trackW = 5.dp.toPx()
                val midY = size.height / 2f
                val norm = ((gainDb + 15f) / 30f).coerceIn(0f, 1f)
                val thumbY = size.height * (1f - norm)

                // Background rail
                drawRoundRect(
                    color = StudioColors.SurfaceElevated,
                    topLeft = Offset(centerX - trackW / 2f, 4f),
                    size = Size(trackW, size.height - 8f),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )

                // Active fill from 0 dB center line to thumb
                val topY = minOf(midY, thumbY)
                val fillH = kotlin.math.abs(thumbY - midY)
                val fillColor = when {
                    !enabled -> StudioColors.TextSecondary.copy(alpha = 0.45f)
                    gainDb >= 0f -> StudioColors.Cyan
                    else -> StudioColors.Violet
                }
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(centerX - trackW / 2f, topY),
                    size = Size(trackW, fillH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )

                // Center 0 dB tick
                drawLine(
                    color = StudioColors.Border,
                    start = Offset(centerX - 6.dp.toPx(), midY),
                    end = Offset(centerX + 6.dp.toPx(), midY),
                    strokeWidth = 1.5f
                )

                // Thumb glow + cap
                drawCircle(
                    color = fillColor.copy(alpha = 0.25f),
                    radius = 9.dp.toPx(),
                    center = Offset(centerX, thumbY)
                )
                drawCircle(
                    color = if (enabled) StudioColors.TextPrimary else StudioColors.TextSecondary,
                    radius = 5.dp.toPx(),
                    center = Offset(centerX, thumbY)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = StudioColors.TextSecondary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}
