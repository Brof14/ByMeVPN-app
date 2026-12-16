package com.example.bymevpn.components

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.example.bymevpn.theme.AppColors
import kotlin.math.PI
import kotlin.math.sin

private data class SnowParticle(
    val x: Float,
    val offset: Float,
    val radiusDp: Float,
    val driftDp: Float,
    val alpha: Float,
    val speed: Float,
    val windPhase: Float
)

private val SnowParticles = listOf(
    SnowParticle(0.04f, 0.12f, 1.15f, 2.8f, 0.22f, 0.78f, 0.2f),
    SnowParticle(0.11f, 0.72f, 1.55f, 3.8f, 0.28f, 1.06f, 1.4f),
    SnowParticle(0.18f, 0.36f, 1.00f, 2.0f, 0.18f, 0.91f, 2.6f),
    SnowParticle(0.25f, 0.88f, 1.30f, 4.0f, 0.25f, 0.72f, 3.3f),
    SnowParticle(0.32f, 0.20f, 1.70f, 4.4f, 0.30f, 1.12f, 4.1f),
    SnowParticle(0.39f, 0.60f, 1.05f, 2.5f, 0.20f, 0.84f, 5.2f),
    SnowParticle(0.46f, 0.04f, 1.45f, 3.5f, 0.26f, 0.96f, 0.8f),
    SnowParticle(0.53f, 0.46f, 1.10f, 2.6f, 0.21f, 0.76f, 2.1f),
    SnowParticle(0.60f, 0.82f, 1.65f, 4.2f, 0.29f, 1.08f, 3.7f),
    SnowParticle(0.67f, 0.28f, 1.00f, 2.3f, 0.18f, 0.89f, 4.8f),
    SnowParticle(0.74f, 0.66f, 1.35f, 3.2f, 0.24f, 0.74f, 5.7f),
    SnowParticle(0.81f, 0.10f, 1.75f, 4.6f, 0.31f, 1.02f, 1.1f),
    SnowParticle(0.88f, 0.52f, 1.05f, 2.4f, 0.19f, 0.82f, 2.9f),
    SnowParticle(0.95f, 0.94f, 1.40f, 3.6f, 0.27f, 1.10f, 4.4f),
    SnowParticle(0.15f, 0.48f, 1.20f, 2.9f, 0.22f, 0.98f, 5.9f),
    SnowParticle(0.43f, 0.76f, 1.50f, 3.7f, 0.27f, 0.86f, 1.8f)
)

@Composable
fun WinterSnowfall(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = remember(context) { context.findLifecycleOwner() }
    var isForeground by remember(lifecycleOwner) {
        mutableStateOf(
            lifecycleOwner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isForeground = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isForeground = false
                else -> Unit
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    if (isForeground) {
        WinterSnowCanvas(modifier)
    }
}

@Composable
private fun WinterSnowCanvas(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "winter-snow")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 11_000, easing = LinearEasing)
        ),
        label = "snowfall-phase"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        SnowParticles.forEach { particle ->
            val progress = (phase * particle.speed + particle.offset) % 1f
            val radius = particle.radiusDp.dp.toPx()
            val x = particle.x * size.width +
                sin(phase * (2f * PI.toFloat()) + particle.windPhase) * particle.driftDp.dp.toPx()
            val y = progress * (size.height + radius * 2f) - radius

            drawCircle(
                color = Color(0xFFEAF5FB).copy(alpha = particle.alpha),
                radius = radius,
                center = Offset(x, y)
            )

            if (particle.radiusDp >= 1.5f) {
                val arm = radius * 1.15f
                val color = Color.White.copy(alpha = particle.alpha * 0.62f)
                drawLine(color, Offset(x - arm, y), Offset(x + arm, y), strokeWidth = radius * 0.48f)
                drawLine(color, Offset(x, y - arm), Offset(x, y + arm), strokeWidth = radius * 0.48f)
            }
        }
    }
}

/**
 * Compact seasonal treatment for the existing ByMeVPN wordmark:
 * a small knitted-red cap and a restrained snowdrift, drawn as vectors.
 */
@Composable
fun WinterBrandWordmark(
    fontSize: TextUnit = 23.sp,
    accentFontSize: TextUnit = fontSize,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .wrapContentSize()
            .padding(top = 3.dp, bottom = 5.dp)
    ) {
        Row(
            modifier = Modifier.padding(bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ByMe",
                color = AppColors.TextPrimary,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.9).sp
            )
            Text(
                text = "VPN",
                color = AppColors.SkyBlue,
                fontSize = accentFontSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.9).sp
            )
        }

        Canvas(modifier = Modifier.matchParentSize()) {
            val snow = Path().apply {
                val base = size.height - 2.dp.toPx()
                moveTo(0f, base)
                cubicTo(
                    size.width * 0.18f, base - 4.dp.toPx(),
                    size.width * 0.27f, base - 1.dp.toPx(),
                    size.width * 0.43f, base - 3.dp.toPx()
                )
                cubicTo(
                    size.width * 0.63f, base - 5.dp.toPx(),
                    size.width * 0.78f, base - 1.dp.toPx(),
                    size.width, base - 3.dp.toPx()
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(snow, Color(0xFFE9F3F7).copy(alpha = 0.94f))
            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = 1.dp.toPx(),
                center = Offset(size.width * 0.78f, size.height - 3.dp.toPx())
            )
        }

        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 5.dp, y = (-3).dp)
                .size(width = 18.dp, height = 14.dp)
        ) {
            val cap = Path().apply {
                moveTo(size.width * 0.08f, size.height * 0.76f)
                cubicTo(
                    size.width * 0.16f, size.height * 0.36f,
                    size.width * 0.38f, size.height * 0.08f,
                    size.width * 0.66f, size.height * 0.20f
                )
                cubicTo(
                    size.width * 0.84f, size.height * 0.28f,
                    size.width * 0.86f, size.height * 0.52f,
                    size.width * 0.92f, size.height * 0.76f
                )
                close()
            }
            drawPath(cap, Color(0xFFD95363))
            drawRoundRect(
                color = Color(0xFFF4F7F9),
                topLeft = Offset(size.width * 0.06f, size.height * 0.66f),
                size = Size(size.width * 0.88f, size.height * 0.22f),
                cornerRadius = CornerRadius(size.height * 0.11f)
            )
            drawCircle(
                color = Color(0xFFF4F7F9),
                radius = size.height * 0.17f,
                center = Offset(size.width * 0.70f, size.height * 0.18f)
            )
        }
    }
}

private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}
