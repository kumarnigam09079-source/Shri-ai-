package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.NeonBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val alphaAnim = remember { Animatable(0f) }
    val scaleAnim = remember { Animatable(0.84f) }

    val infiniteTransition = rememberInfiniteTransition(label = "splash_rings")
    val outerAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(8000, easing = LinearEasing), RepeatMode.Restart),
        label = "outer_angle"
    )
    val innerAngle by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart),
        label = "inner_angle"
    )

    LaunchedEffect(Unit) {
        alphaAnim.animateTo(1f, tween(550, easing = FastOutSlowInEasing))
        scaleAnim.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        progress.animateTo(1f, tween(1350, easing = FastOutSlowInEasing))
        delay(220)
        onFinished()
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(DeepNavy, VoidBlack)))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished
            )
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_hud_backdrop_1797965959697),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.45f)
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(horizontal = 32.dp)
                .alpha(alphaAnim.value)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(210.dp)
                    .scale(scaleAnim.value)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = minOf(size.width, size.height) / 2f

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(NeonCyan.copy(alpha = 0.28f), NeonBlue.copy(alpha = 0.10f), Color.Transparent),
                            center = center,
                            radius = maxR
                        ),
                        radius = maxR,
                        center = center
                    )

                    rotate(degrees = outerAngle, pivot = center) {
                        val r = maxR * 0.92f
                        val tl = Offset(center.x - r, center.y - r)
                        val sz = Size(r * 2f, r * 2f)
                        drawArc(NeonCyan.copy(0.8f), 0f, 80f, false, tl, sz, style = Stroke(4f, cap = StrokeCap.Round))
                        drawArc(NeonCyan.copy(0.55f), 130f, 95f, false, tl, sz, style = Stroke(3f, cap = StrokeCap.Round))
                        drawArc(NeonBlue.copy(0.75f), 265f, 65f, false, tl, sz, style = Stroke(4f, cap = StrokeCap.Round))
                    }

                    rotate(degrees = innerAngle, pivot = center) {
                        val r = maxR * 0.78f
                        val tl = Offset(center.x - r, center.y - r)
                        val sz = Size(r * 2f, r * 2f)
                        drawArc(NeonBlue.copy(0.85f), 20f, 110f, false, tl, sz, style = Stroke(6f, cap = StrokeCap.Round))
                        drawArc(NeonCyan.copy(0.85f), 190f, 110f, false, tl, sz, style = Stroke(6f, cap = StrokeCap.Round))
                    }
                }

                Box(
                    modifier = Modifier
                        .size(126.dp)
                        .clip(CircleShape)
                        .border(2.dp, NeonCyan.copy(alpha = 0.85f), CircleShape)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.shri_ai_icon_1797965961581),
                        contentDescription = stringResource(R.string.cd_shri_logo),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = "SHRI AI",
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 36.sp,
                letterSpacing = 6.sp,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.labelMedium,
                color = NeonCyan,
                letterSpacing = 2.4.sp
            )

            Spacer(modifier = Modifier.height(34.dp))

            // Glowing boot progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.78f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(NeonCyan.copy(alpha = 0.16f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(NeonBlue, NeonCyan)))
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = if (progress.value >= 0.92f) {
                    stringResource(R.string.splash_ready)
                } else {
                    "${stringResource(R.string.splash_initializing)} · ${(progress.value * 100).toInt()}%"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF9AD9EB),
                letterSpacing = 1.6.sp
            )
        }
    }
}
