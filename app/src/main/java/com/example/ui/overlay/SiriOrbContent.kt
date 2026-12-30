package com.example.ui.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

private val CyanGlow = Color(0xFF00E5FF)
private val SkyCyan = Color(0xFF22D3EE)
private val BlueGlow = Color(0xFF3B82F6)
private val PurpleGlow = Color(0xFF8B5CF6)
private val MagentaGlow = Color(0xFFC084FC)
private val ErrorGlow = Color(0xFFFF5252)
private val PillBg = Color(0xA6030712)

/**
 * Apple Siri / Jarvis inspired minimal floating circular orb (~72dp core inside a 108dp soft glow halo).
 * Transparent background with NO rectangular card or panel so the user's active app stays fully visible.
 *
 * Interactions:
 * - Tap orb: start / retry listening immediately
 * - Long-press orb: dismiss orb
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SiriPopupCard(
    state: SiriOverlayState,
    onMicTap: () -> Unit,
    onOpenFullApp: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = state.isVisible,
        enter = scaleIn(
            initialScale = 0.45f,
            animationSpec = spring(stiffness = 480f, dampingRatio = 0.68f)
        ) + fadeIn(tween(180)),
        exit = scaleOut(
            targetScale = 0.45f,
            animationSpec = tween(160)
        ) + fadeOut(tween(150))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
            modifier = modifier
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .testTag("siri_floating_popup")
        ) {
            // Ultra-minimal single-line status whisper pill ONLY for brief error or active spoken words
            val minimalLabel = when {
                !state.errorText.isNullOrBlank() -> state.errorText
                state.phase == SiriPopupPhase.LISTENING && state.userTranscript.isNotBlank() -> state.userTranscript
                else -> null
            }
            AnimatedVisibility(
                visible = !minimalLabel.isNullOrBlank(),
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(120))
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PillBg,
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .padding(bottom = 6.dp)
                ) {
                    Text(
                        text = minimalLabel.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.errorText != null) ErrorGlow else Color.White.copy(alpha = 0.92f),
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }

            // Tiny 72dp circular glowing orb (inside 104dp transparent glow halo canvas)
            SiriGlowingMiniOrb(
                phase = state.phase,
                rmsLevel = state.rmsLevel,
                onClick = onMicTap,
                onLongClick = onDismiss
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiriGlowingMiniOrb(
    phase: SiriPopupPhase,
    rmsLevel: Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "siri_mini_orb")
    val spinAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (phase) {
                    SiriPopupPhase.THINKING -> 1_100
                    SiriPopupPhase.SPEAKING -> 1_700
                    SiriPopupPhase.LISTENING -> 2_200
                    else -> 2_800
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "mini_orb_spin"
    )
    val breathe by transition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.10f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (phase) {
                    SiriPopupPhase.SPEAKING -> 620
                    SiriPopupPhase.THINKING -> 760
                    else -> 1_150
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mini_orb_breathe"
    )
    val smoothRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 460f, dampingRatio = 0.65f),
        label = "mini_orb_rms"
    )

    val phaseDescription = when (phase) {
        SiriPopupPhase.LISTENING -> "SHRI AI listening. Tap to retry, long press to close."
        SiriPopupPhase.THINKING -> "SHRI AI thinking."
        SiriPopupPhase.SPEAKING -> "SHRI AI speaking."
        SiriPopupPhase.ERROR -> "SHRI AI error. Tap to retry."
        else -> "SHRI AI active."
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(104.dp)
            .semantics { contentDescription = phaseDescription }
            .clip(CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("siri_orb_button")
    ) {
        Canvas(modifier = Modifier.size(104.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            // Core glowing orb radius ≈ 36dp (72dp total diameter — right in the 65–80dp Siri sweet spot)
            val coreBaseR = 35.dp.toPx()
            val dynamicScale = when (phase) {
                SiriPopupPhase.LISTENING -> 0.96f + smoothRms * 0.24f
                SiriPopupPhase.SPEAKING -> breathe * 1.03f
                SiriPopupPhase.THINKING -> 0.94f + (breathe - 0.90f) * 0.35f
                else -> breathe * 0.96f
            }
            val coreR = coreBaseR * dynamicScale
            val haloR = (coreR * 1.48f).coerceAtMost(size.minDimension * 0.495f)

            val isError = phase == SiriPopupPhase.ERROR
            val primaryGlow = if (isError) ErrorGlow else CyanGlow
            val secondaryGlow = if (isError) Color(0xFFFF8A65) else PurpleGlow
            val midGlow = if (isError) ErrorGlow else BlueGlow

            // Outer ambient glow halo (completely transparent edge)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = if (phase == SiriPopupPhase.LISTENING) 0.52f else 0.38f),
                        secondaryGlow.copy(alpha = 0.28f),
                        midGlow.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = haloR
                ),
                radius = haloR,
                center = center
            )

            // Deep translucent glass base sphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0A1432),
                        Color(0xEE04091A)
                    ),
                    center = center,
                    radius = coreR
                ),
                radius = coreR,
                center = center
            )

            // Rotating Siri-style iridescent internal plasma blobs
            val rad1 = Math.toRadians(spinAngle.toDouble())
            val rad2 = Math.toRadians((-spinAngle * 1.25 + 120.0))
            val rad3 = Math.toRadians((spinAngle * 0.8 + 240.0))
            val offsetDist = coreR * 0.36f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primaryGlow.copy(alpha = 0.92f), Color.Transparent),
                    center = Offset(
                        center.x + cos(rad1).toFloat() * offsetDist,
                        center.y + sin(rad1).toFloat() * offsetDist
                    ),
                    radius = coreR * 0.92f
                ),
                radius = coreR * 0.92f,
                center = center,
                blendMode = BlendMode.Screen
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondaryGlow.copy(alpha = 0.90f), Color.Transparent),
                    center = Offset(
                        center.x + cos(rad2).toFloat() * offsetDist,
                        center.y + sin(rad2).toFloat() * offsetDist
                    ),
                    radius = coreR * 0.88f
                ),
                radius = coreR * 0.88f,
                center = center,
                blendMode = BlendMode.Screen
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (if (isError) Color(0xFFFF6E40) else BlueGlow).copy(alpha = 0.85f),
                        Color.Transparent
                    ),
                    center = Offset(
                        center.x + cos(rad3).toFloat() * (offsetDist * 0.85f),
                        center.y + sin(rad3).toFloat() * (offsetDist * 0.85f)
                    ),
                    radius = coreR * 0.86f
                ),
                radius = coreR * 0.86f,
                center = center,
                blendMode = BlendMode.Screen
            )

            // Bright crisp outer energy rim
            val ringDiameter = coreR * 2f
            val ringTopLeft = Offset(center.x - coreR, center.y - coreR)
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(primaryGlow, midGlow, secondaryGlow, MagentaGlow, primaryGlow),
                    center = center
                ),
                radius = coreR,
                center = center,
                style = Stroke(width = 2.4.dp.toPx())
            )

            // Animated sweeping arc for THINKING / SPEAKING feedback
            if (phase == SiriPopupPhase.THINKING || phase == SiriPopupPhase.SPEAKING) {
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.9f), SkyCyan, Color.Transparent),
                        center = center
                    ),
                    startAngle = spinAngle * 1.4f,
                    sweepAngle = if (phase == SiriPopupPhase.THINKING) 140f else 220f,
                    useCenter = false,
                    topLeft = Offset(ringTopLeft.x - 4.dp.toPx(), ringTopLeft.y - 4.dp.toPx()),
                    size = Size(ringDiameter + 8.dp.toPx(), ringDiameter + 8.dp.toPx()),
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Soft glossy top-center light sheen (Apple Siri glass polish)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f),
                        Color.Transparent
                    ),
                    center = Offset(center.x - coreR * 0.22f, center.y - coreR * 0.28f),
                    radius = coreR * 0.48f
                ),
                radius = coreR * 0.46f,
                center = Offset(center.x - coreR * 0.16f, center.y - coreR * 0.22f)
            )
        }
    }
}
