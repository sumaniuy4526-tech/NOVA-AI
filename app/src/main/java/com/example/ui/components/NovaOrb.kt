package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.NovaPrimary
import com.example.ui.theme.NovaSecondary
import com.example.ui.theme.NovaTertiary
import kotlin.math.cos
import kotlin.math.sin

enum class NovaOrbMode {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

@Composable
fun NovaOrb(
    modifier: Modifier = Modifier,
    size: Dp = 180.dp,
    mode: NovaOrbMode = NovaOrbMode.IDLE,
    rmsLevel: Float = 0f,
    contentDescriptionText: String = "NOVA AI glowing orb"
) {
    val infiniteTransition = rememberInfiniteTransition(label = "nova_orb_transition")

    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mode) {
                    NovaOrbMode.THINKING -> 2200
                    NovaOrbMode.LISTENING -> 4200
                    NovaOrbMode.SPEAKING -> 3400
                    NovaOrbMode.IDLE -> 8000
                },
                easing = LinearEasing
            )
        ),
        label = "orb_rotation"
    )

    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (mode) {
                    NovaOrbMode.SPEAKING -> 650
                    NovaOrbMode.THINKING -> 900
                    NovaOrbMode.LISTENING -> 1100
                    NovaOrbMode.IDLE -> 2200
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    val animatedRms by animateFloatAsState(
        targetValue = if (mode == NovaOrbMode.LISTENING) rmsLevel.coerceIn(0f, 1f) else 0f,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.65f),
        label = "orb_rms"
    )

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDescriptionText },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val dynamicScale = pulse + (animatedRms * 0.22f)
            val baseRadius = minDim * 0.29f * dynamicScale

            // Outer ambient glow
            val haloRadius = minDim * 0.48f * (1f + animatedRms * 0.12f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NovaPrimary.copy(alpha = if (mode == NovaOrbMode.IDLE) 0.30f else 0.52f),
                        NovaSecondary.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = center
            )

            // Secondary reactive soundwave ring when listening or speaking
            if (mode == NovaOrbMode.LISTENING || mode == NovaOrbMode.SPEAKING) {
                val ringRadius = minDim * (0.37f + animatedRms * 0.11f) * pulse
                drawCircle(
                    color = NovaSecondary.copy(alpha = 0.35f + animatedRms * 0.35f),
                    radius = ringRadius.coerceAtMost(minDim * 0.48f),
                    center = center,
                    style = Stroke(width = minDim * 0.015f)
                )
            }

            // Rotating orbital light rings
            rotate(degrees = rotation, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            NovaSecondary.copy(alpha = 0.85f),
                            NovaPrimary.copy(alpha = 0.90f),
                            Color.Transparent
                        ),
                        center = center
                    ),
                    radius = baseRadius * 1.18f,
                    center = center,
                    style = Stroke(
                        width = minDim * 0.022f,
                        cap = StrokeCap.Round
                    )
                )
            }

            rotate(degrees = -rotation * 1.35f + 45f, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            NovaTertiary.copy(alpha = 0.75f),
                            NovaSecondary.copy(alpha = 0.65f),
                            Color.Transparent
                        ),
                        center = center
                    ),
                    radius = baseRadius * 1.32f,
                    center = center,
                    style = Stroke(
                        width = minDim * 0.014f,
                        cap = StrokeCap.Round
                    )
                )
            }

            // Core luminous sphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        NovaSecondary.copy(alpha = 0.95f),
                        NovaPrimary,
                        Color(0xFF3B1D8E)
                    ),
                    center = Offset(
                        center.x - baseRadius * 0.22f,
                        center.y - baseRadius * 0.22f
                    ),
                    radius = baseRadius * 1.45f
                ),
                radius = baseRadius,
                center = center
            )

            // Orbiting energy node
            val angleRad = Math.toRadians(rotation.toDouble())
            val orbitR = baseRadius * 1.25f
            val dotCenter = Offset(
                x = center.x + (cos(angleRad) * orbitR).toFloat(),
                y = center.y + (sin(angleRad) * orbitR).toFloat()
            )
            drawCircle(
                color = NovaSecondary,
                radius = minDim * 0.022f,
                center = dotCenter
            )
        }
    }
}
