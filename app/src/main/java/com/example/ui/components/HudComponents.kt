package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import com.example.R
import com.example.ui.AiCoreStatus
import com.example.ui.theme.ShriTheme

@Composable
fun ShriHudBackground(
    showBackdropArt: Boolean = true,
    content: @Composable () -> Unit
) {
    val hud = ShriTheme.hud
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(hud.backgroundStart, hud.backgroundEnd)
                )
            )
    ) {
        if (hud.isDark && showBackdropArt) {
            Image(
                painter = painterResource(id = R.drawable.img_hud_backdrop_1797965959697),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.32f)
            )
        }
        content()
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    borderColor: Color = ShriTheme.hud.glassBorder,
    containerColor: Color = ShriTheme.hud.glassSurface,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.border(BorderStroke(1.dp, borderColor), shape),
        shape = shape,
        color = containerColor,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun AiStatusBadge(
    status: AiCoreStatus,
    modifier: Modifier = Modifier
) {
    val hud = ShriTheme.hud
    val dotColor = when (status) {
        AiCoreStatus.ONLINE -> hud.onlineDot
        AiCoreStatus.LISTENING -> hud.listeningColor
        AiCoreStatus.THINKING -> hud.thinkingColor
        AiCoreStatus.SPEAKING -> hud.speakingColor
        AiCoreStatus.ERROR -> hud.errorColor
    }
    val labelRes = when (status) {
        AiCoreStatus.ONLINE -> R.string.status_online
        AiCoreStatus.LISTENING -> R.string.status_listening
        AiCoreStatus.THINKING -> R.string.status_thinking
        AiCoreStatus.SPEAKING -> R.string.status_speaking
        AiCoreStatus.ERROR -> R.string.status_error
    }

    val infiniteTransition = rememberInfiniteTransition(label = "status_dot")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (status == AiCoreStatus.ONLINE) 1400 else 500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "status_pulse"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(dotColor.copy(alpha = 0.14f))
            .border(1.dp, dotColor.copy(alpha = 0.48f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .alpha(pulseAlpha)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = dotColor,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun ShriBrandLogo(
    modifier: Modifier = Modifier,
    iconSize: Dp = 32.dp
) {
    val hud = ShriTheme.hud
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .clip(CircleShape)
                .border(1.2.dp, hud.cyanGlow.copy(alpha = 0.8f), CircleShape)
        ) {
            Image(
                painter = painterResource(id = R.drawable.shri_ai_icon_1797965961581),
                contentDescription = stringResource(R.string.cd_shri_logo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = "SHRI AI",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "JARVIS CORE",
                style = MaterialTheme.typography.labelSmall,
                color = hud.cyanGlow
            )
        }
    }
}

@Composable
fun TypingWaveIndicator(modifier: Modifier = Modifier) {
    val hud = ShriTheme.hud
    val transition = rememberInfiniteTransition(label = "typing_wave")
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        repeat(4) { idx ->
            val phase by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 520, delayMillis = idx * 110, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar_$idx"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((8 + 14 * phase).dp)
                    .clip(RoundedCornerShape(50))
                    .background(hud.cyanGlow.copy(alpha = 0.45f + 0.55f * phase))
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "PROCESSING...",
            style = MaterialTheme.typography.labelSmall,
            color = hud.cyanGlow
        )
    }
}

@Composable
fun QuickActionChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hud = ShriTheme.hud
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = hud.glassSurface,
        border = BorderStroke(1.dp, hud.glassBorder),
        modifier = modifier.height(48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = hud.cyanGlow,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1
            )
        }
    }
}
