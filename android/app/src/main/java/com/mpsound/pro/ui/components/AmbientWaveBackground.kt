package com.mpsound.pro.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mpsound.pro.ui.theme.StudioColors
import kotlin.math.PI
import kotlin.math.sin

private const val AGSL_WAVE_SHADER = """
    uniform float2 resolution;
    uniform float time;
    uniform float energy;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
        float3 baseCol = float3(0.027, 0.035, 0.059);

        float amp = 0.035 + 0.055 * energy;
        float w1 = 0.24 + amp * sin(uv.x * 5.2 + time * 1.1) * cos(uv.x * 2.1 - time * 0.45);
        float w2 = 0.29 + (amp * 0.85) * sin(uv.x * 7.8 - time * 0.9 + 1.3);
        float w3 = 0.34 + (amp * 0.65) * cos(uv.x * 3.7 + time * 0.7 - 0.8);

        float g1 = 0.0045 / (abs(uv.y - w1) + 0.012);
        float g2 = 0.0040 / (abs(uv.y - w2) + 0.015);
        float g3 = 0.0032 / (abs(uv.y - w3) + 0.018);

        float3 cyan = float3(0.133, 0.827, 0.933);
        float3 violet = float3(0.506, 0.549, 0.973);
        float3 emerald = float3(0.204, 0.827, 0.600);

        float verticalFade = smoothstep(0.75, 0.05, uv.y);
        float3 glow = (cyan * g1 + violet * g2 + emerald * g3 * 0.45) * (0.24 + 0.26 * energy) * verticalFade;
        float3 col = clamp(baseCol + glow, 0.0, 1.0);
        return half4(col, 1.0);
    }
"""

/**
 * Ambient luminous acoustic wave background:
 * - Uses native AGSL RuntimeShader on Android 13+ (API >= 33).
 * - Automatically falls back to smooth Jetpack Compose Canvas waves on Android 9-12 (API < 33).
 */
@Composable
fun AmbientWaveBackground(
    energy: Float,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "ambient_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val clampedEnergy = energy.coerceIn(0.1f, 1.0f)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslWaveCanvas(phase = phase, energy = clampedEnergy, modifier = modifier)
    } else {
        FallbackWaveCanvas(phase = phase, energy = clampedEnergy, modifier = modifier)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslWaveCanvas(
    phase: Float,
    energy: Float,
    modifier: Modifier
) {
    val shader = remember { RuntimeShader(AGSL_WAVE_SHADER) }
    val brush = remember(shader) { ShaderBrush(shader) }

    Canvas(modifier = modifier.fillMaxSize()) {
        shader.setFloatUniform("resolution", size.width, size.height)
        shader.setFloatUniform("time", phase)
        shader.setFloatUniform("energy", energy)
        drawRect(brush = brush)
    }
}

@Composable
private fun FallbackWaveCanvas(
    phase: Float,
    energy: Float,
    modifier: Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = StudioColors.Background)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    StudioColors.Cyan.copy(alpha = 0.14f * energy),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.25f, size.height * 0.18f),
                radius = size.width * 0.7f
            )
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    StudioColors.Violet.copy(alpha = 0.14f * energy),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.8f, size.height * 0.25f),
                radius = size.width * 0.65f
            )
        )

        val steps = 48
        val waveConfigs = listOf(
            Triple(0.20f, 5.0f, StudioColors.Cyan.copy(alpha = 0.32f)),
            Triple(0.24f, 7.2f, StudioColors.Violet.copy(alpha = 0.26f)),
            Triple(0.28f, 3.6f, StudioColors.Emerald.copy(alpha = 0.18f))
        )
        waveConfigs.forEachIndexed { idx, (yFrac, freq, color) ->
            val path = Path()
            val baseY = size.height * yFrac
            val amp = size.height * (0.02f + 0.03f * energy)
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val x = t * size.width
                val y = baseY + amp * sin(t * freq + phase * (if (idx % 2 == 0) 1f else -1f) + idx)
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path = path, color = color, style = Stroke(width = 3.5f))
        }
    }
}
