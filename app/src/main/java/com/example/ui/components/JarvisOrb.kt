package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.AiCoreStatus
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.ShriTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JarvisOrb(
    status: AiCoreStatus,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 252.dp
) {
    val hud = ShriTheme.hud
    val primaryColor = when (status) {
        AiCoreStatus.ONLINE -> hud.cyanGlow
        AiCoreStatus.LISTENING -> hud.listeningColor
        AiCoreStatus.THINKING -> hud.purpleGlow
        AiCoreStatus.SPEAKING -> hud.speakingColor
        AiCoreStatus.ERROR -> hud.errorColor
    }
    val secondaryColor = when (status) {
        AiCoreStatus.ONLINE -> hud.purpleGlow
        AiCoreStatus.LISTENING -> hud.purpleGlow
        AiCoreStatus.THINKING -> hud.blueGlow
        AiCoreStatus.SPEAKING -> hud.cyanGlow
        AiCoreStatus.ERROR -> hud.warningColor
    }

    val infiniteTransition = rememberInfiniteTransition(label = "jarvis_orb_transition")

    val slowRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    AiCoreStatus.THINKING -> 2200
                    AiCoreStatus.LISTENING -> 4200
                    AiCoreStatus.SPEAKING -> 3400
                    else -> 14000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_slow_rotation"
    )

    val counterRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    AiCoreStatus.THINKING -> 1600
                    AiCoreStatus.LISTENING -> 2900
                    AiCoreStatus.SPEAKING -> 2400
                    else -> 9800
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_counter_rotation"
    )

    val breathScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    AiCoreStatus.SPEAKING -> 380
                    AiCoreStatus.LISTENING -> 520
                    AiCoreStatus.THINKING -> 680
                    else -> 2100
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breath"
    )

    val pulseWave by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AiCoreStatus.LISTENING) 1100 else 1800,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_pulse_wave"
    )

    val cdLabel = stringResource(R.string.cd_voice_orb)
    val dynamicBoost = if (status == AiCoreStatus.LISTENING) rmsLevel * 0.14f else 0f
    val coreScale = (breathScale + dynamicBoost).coerceIn(0.86f, 1.18f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .semantics { contentDescription = cdLabel }
            .testTag("jarvis_orb_button")
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = primaryColor),
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val center = Offset(w / 2f, h / 2f)
            val maxR = minOf(w, h) / 2f

            // Multi-stop neon blue & purple ambient halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = if (status == AiCoreStatus.LISTENING) 0.44f else 0.30f),
                        secondaryColor.copy(alpha = 0.22f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR * (0.98f * coreScale).coerceAtMost(1.0f)
                ),
                radius = maxR,
                center = center
            )

            // Expanding sonar ring when actively listening, thinking, or speaking
            if (status == AiCoreStatus.LISTENING || status == AiCoreStatus.SPEAKING || status == AiCoreStatus.THINKING) {
                val rippleR = maxR * (0.50f + 0.45f * pulseWave)
                drawCircle(
                    brush = Brush.linearGradient(listOf(primaryColor, secondaryColor)),
                    radius = rippleR,
                    center = center,
                    alpha = (1f - pulseWave) * 0.55f,
                    style = Stroke(width = maxR * 0.018f)
                )
            }

            // Outer gradient halo ring
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.35f),
                        secondaryColor.copy(alpha = 0.65f),
                        primaryColor.copy(alpha = 0.25f),
                        secondaryColor.copy(alpha = 0.50f),
                        primaryColor.copy(alpha = 0.35f)
                    ),
                    center = center
                ),
                radius = maxR * 0.90f,
                center = center,
                style = Stroke(width = maxR * 0.012f)
            )

            // Reactive radial equalizer bars / ticks around the perimeter
            val tickCount = 56
            val tickBase = maxR * 0.80f
            for (i in 0 until tickCount) {
                val angleDeg = i * (360f / tickCount) + slowRotation * 0.4f
                val angleRad = angleDeg * PI / 180.0
                val isMajor = i % 4 == 0
                val wave = when (status) {
                    AiCoreStatus.LISTENING -> {
                        val s = sin((i * 0.85f + slowRotation * 0.16f).toDouble()).toFloat() * 0.5f + 0.5f
                        0.03f + s * (0.06f + rmsLevel * 0.08f)
                    }
                    AiCoreStatus.SPEAKING -> {
                        val s = sin((i * 1.15f + slowRotation * 0.22f).toDouble()).toFloat() * 0.5f + 0.5f
                        0.025f + s * 0.09f
                    }
                    AiCoreStatus.THINKING -> {
                        val s = cos((i * 0.65f - slowRotation * 0.18f).toDouble()).toFloat() * 0.5f + 0.5f
                        0.015f + s * 0.045f
                    }
                    else -> 0f
                }
                val tickInner = maxR * (if (isMajor) 0.77f else 0.80f)
                val tickOuter = (tickBase + maxR * ((if (isMajor) 0.09f else 0.055f) + wave)).coerceAtMost(maxR * 0.96f)
                val start = Offset(
                    center.x + cos(angleRad).toFloat() * tickInner,
                    center.y + sin(angleRad).toFloat() * tickInner
                )
                val end = Offset(
                    center.x + cos(angleRad).toFloat() * tickOuter,
                    center.y + sin(angleRad).toFloat() * tickOuter
                )
                drawLine(
                    color = if (i % 2 == 0) primaryColor.copy(alpha = if (isMajor) 0.92f else 0.52f)
                    else secondaryColor.copy(alpha = if (isMajor) 0.88f else 0.45f),
                    start = start,
                    end = end,
                    strokeWidth = if (isMajor) maxR * 0.019f else maxR * 0.010f,
                    cap = StrokeCap.Round
                )
            }

            // Counter-rotating neon blue→purple arc ring 1
            rotate(degrees = counterRotation, pivot = center) {
                val r1 = maxR * 0.70f
                val topLeft = Offset(center.x - r1, center.y - r1)
                val arcSize = Size(r1 * 2f, r1 * 2f)
                val gradientBrush = Brush.sweepGradient(
                    colors = listOf(primaryColor, secondaryColor, primaryColor),
                    center = center
                )
                listOf(0f to 74f, 112f to 96f, 236f to 62f, 320f to 24f).forEach { (start, sweep) ->
                    drawArc(
                        brush = gradientBrush,
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = maxR * 0.032f, cap = StrokeCap.Round)
                    )
                }
            }

            // Rotating purple→blue energy ring 2
            rotate(degrees = slowRotation, pivot = center) {
                val r2 = maxR * 0.58f
                val topLeft = Offset(center.x - r2, center.y - r2)
                val arcSize = Size(r2 * 2f, r2 * 2f)
                val gradientBrush = Brush.sweepGradient(
                    colors = listOf(secondaryColor, primaryColor, secondaryColor),
                    center = center
                )
                listOf(14f to 108f, 150f to 78f, 258f to 74f).forEach { (start, sweep) ->
                    drawArc(
                        brush = gradientBrush,
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = maxR * 0.038f, cap = StrokeCap.Round)
                    )
                }
            }

            // Inner glowing glass core disc
            val coreRadius = maxR * 0.46f * coreScale.coerceAtMost(1.06f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = if (hud.isDark) 0.46f else 0.30f),
                        secondaryColor.copy(alpha = if (hud.isDark) 0.30f else 0.18f),
                        if (hud.isDark) Color(0xEB04030D) else Color(0xF2FFFFFF)
                    ),
                    center = center,
                    radius = coreRadius
                ),
                radius = coreRadius,
                center = center
            )

            // Crisp dual-color core rim
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(primaryColor, secondaryColor, primaryColor)
                ),
                radius = coreRadius,
                center = center,
                style = Stroke(width = maxR * 0.024f)
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = when (status) {
                    AiCoreStatus.ONLINE -> Icons.Filled.Mic
                    AiCoreStatus.LISTENING -> Icons.Filled.GraphicEq
                    AiCoreStatus.THINKING -> Icons.Filled.AutoAwesome
                    AiCoreStatus.SPEAKING -> Icons.Filled.GraphicEq
                    AiCoreStatus.ERROR -> Icons.Filled.Refresh
                },
                contentDescription = null,
                tint = if (hud.isDark) Color.White else primaryColor,
                modifier = Modifier.size((size.value * 0.14f).dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "SHRI",
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.088f).sp,
                letterSpacing = 3.sp,
                color = if (hud.isDark) Color.White else MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = when (status) {
                    AiCoreStatus.ONLINE -> "TAP OR SAY HEY SHRI"
                    AiCoreStatus.LISTENING -> "LISTENING"
                    AiCoreStatus.THINKING -> "THINKING"
                    AiCoreStatus.SPEAKING -> "SPEAKING"
                    AiCoreStatus.ERROR -> "RETRY"
                },
                style = MaterialTheme.typography.labelSmall,
                color = primaryColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.1.sp
            )
        }
    }
}
