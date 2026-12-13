package com.safari.zyra.core.ui.brand

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.safari.zyra.core.ui.PerformanceTier
import com.safari.zyra.core.ui.theme.ZyraColors
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PlasmaAura(
    modifier: Modifier = Modifier,
    reduceEffects: Boolean = false,
    intensity: Float = 1f
) {
    val context = LocalContext.current
    val tier = remember { PerformanceTier.current(context) }
    val clampedIntensity = intensity.coerceIn(0.2f, 1.5f)

    if (reduceEffects) {
        StaticPlasmaFallback(modifier = modifier, intensity = clampedIntensity)
        return
    }

    val transition = rememberInfiniteTransition(label = "plasma-aura")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.2831855f,
        animationSpec = infiniteRepeatable(
            animation = tween(9000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "plasma-phase"
    )

    when {
        tier == PerformanceTier.HIGH && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            val shaderOk = remember { runCatching { AgslPlasmaHelper.createShader() }.isSuccess }
            if (shaderOk) {
                AgslPlasmaCanvas(modifier = modifier, phase = phase, intensity = clampedIntensity)
            } else {
                CanvasBlobAura(modifier = modifier, phase = phase, intensity = clampedIntensity, useBlur = true)
            }
        }
        tier.allowsBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            CanvasBlobAura(modifier = modifier, phase = phase, intensity = clampedIntensity, useBlur = true)
        }
        else -> {
            CanvasBlobAura(modifier = modifier, phase = phase, intensity = clampedIntensity, useBlur = false)
        }
    }
}

@Composable
private fun StaticPlasmaFallback(modifier: Modifier, intensity: Float) {
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.55f
        drawCircle(
            brush = Brush.radialGradient(
                listOf(
                    ZyraColors.cyan.copy(alpha = (0.16f * intensity).coerceAtMost(0.45f)),
                    ZyraColors.violet.copy(alpha = (0.12f * intensity).coerceAtMost(0.35f)),
                    Color.Transparent
                ),
                center = center,
                radius = r
            ),
            radius = r,
            center = center
        )
    }
}

@Composable
private fun CanvasBlobAura(
    modifier: Modifier,
    phase: Float,
    intensity: Float,
    useBlur: Boolean
) {
    val canvasModifier = if (useBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.fillMaxSize().blur(24.dp)
    } else {
        Modifier.fillMaxSize()
    }
    Box(modifier) {
        Canvas(modifier = canvasModifier) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radius = size.minDimension * 0.45f
            val dx = cos(phase) * radius * 0.16f
            val dy = sin(phase) * radius * 0.16f

            drawCircle(
                brush = Brush.radialGradient(
                    listOf(ZyraColors.cyan.copy(alpha = (0.26f * intensity).coerceAtMost(0.55f)), Color.Transparent),
                    center = Offset(cx + dx, cy + dy),
                    radius = radius
                ),
                radius = radius,
                center = Offset(cx + dx, cy + dy)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(ZyraColors.magenta.copy(alpha = (0.20f * intensity).coerceAtMost(0.45f)), Color.Transparent),
                    center = Offset(cx - dx, cy - dy),
                    radius = radius * 0.9f
                ),
                radius = radius * 0.9f,
                center = Offset(cx - dx, cy - dy)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(ZyraColors.violet.copy(alpha = (0.24f * intensity).coerceAtMost(0.5f)), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = radius * 1.1f
                ),
                radius = radius * 1.1f,
                center = Offset(cx, cy)
            )
        }
    }
}

@RequiresApi(33)
@Composable
private fun AgslPlasmaCanvas(modifier: Modifier, phase: Float, intensity: Float) {
    val shader = remember { AgslPlasmaHelper.createShader() }
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("uTime", phase)
        shader.setFloatUniform("uIntensity", intensity)
        drawRect(brush = ShaderBrush(shader))
    }
}

@RequiresApi(33)
private object AgslPlasmaHelper {
    private const val SHADER_SOURCE = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float uIntensity;

        half4 main(float2 fragCoord) {
            float2 uv = (fragCoord - 0.5 * uResolution) / min(uResolution.x, uResolution.y);
            float d = length(uv);
            float w1 = sin(uv.x * 4.5 + uTime) * cos(uv.y * 4.5 - uTime);
            float w2 = sin((uv.x + uv.y) * 3.2 - uTime * 1.3);
            float field = smoothstep(0.65, 0.0, d + 0.12 * (w1 + w2));
            float3 cyan = float3(0.0, 0.898, 1.0);
            float3 violet = float3(0.486, 0.302, 1.0);
            float3 magenta = float3(1.0, 0.169, 0.839);
            float3 col = mix(violet, cyan, 0.5 + 0.5 * w1);
            col = mix(col, magenta, 0.25 + 0.25 * w2);
            float alpha = clamp(field * 0.38 * uIntensity, 0.0, 0.65);
            return half4(col * alpha, alpha);
        }
    """

    fun createShader(): RuntimeShader = RuntimeShader(SHADER_SOURCE)
}
