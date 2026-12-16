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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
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
import kotlin.math.cos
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
    SnowParticle(0.43f, 0.76f, 1.50f, 3.7f, 0.27f, 0.86f, 1.8f),
    SnowParticle(0.07f, 0.58f, 1.85f, 4.7f, 0.24f, 0.74f, 0.7f),
    SnowParticle(0.29f, 0.14f, 1.25f, 3.1f, 0.22f, 1.03f, 2.0f),
    SnowParticle(0.57f, 0.91f, 1.95f, 4.8f, 0.28f, 0.81f, 3.1f),
    SnowParticle(0.76f, 0.39f, 1.35f, 3.3f, 0.23f, 0.93f, 4.6f),
    SnowParticle(0.92f, 0.67f, 1.75f, 4.2f, 0.27f, 1.07f, 5.5f),
    SnowParticle(0.36f, 0.05f, 1.10f, 2.7f, 0.20f, 0.88f, 1.2f)
)

@Composable
fun WinterSnowfall(modifier: Modifier = Modifier, storm: Boolean = false) {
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
        WinterSnowCanvas(modifier, storm)
    }
}

@Composable
private fun WinterSnowCanvas(modifier: Modifier, storm: Boolean) {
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
        val cycle = 2f * PI.toFloat()
        val stormWind = if (storm) 38.dp.toPx() else 0f

        for (particle in SnowParticles) {
            val progress = (phase * particle.speed * (if (storm) 2.75f else 1f) + particle.offset) % 1f
            val radius = particle.radiusDp.dp.toPx() * if (storm) 1.45f else 1f
            val wind = if (storm) {
                sin(phase * cycle + particle.windPhase) * stormWind - progress * 18.dp.toPx()
            } else {
                sin(phase * cycle + particle.windPhase) * particle.driftDp.dp.toPx()
            }
            val x = particle.x * size.width + wind
            val y = progress * (size.height + radius * 2f) - radius
            val alpha = if (storm) 0.92f else particle.alpha
            val flakeColor = Color(0xFFF4FAFF).copy(alpha = alpha)
            val arm = radius * if (particle.radiusDp >= 1.5f) 2.2f else 1.65f
            val stroke = (radius * 0.32f).coerceAtLeast(0.55.dp.toPx())
            val rotation = sin(phase * cycle + particle.windPhase) * if (storm) 0.38f else 0.18f

            // Six-armed flakes with forked tips, rather than dots or simple crosses.
            for (axis in 0 until 3) {
                val angle = rotation + axis * (PI.toFloat() / 3f)
                val dx = cos(angle) * arm
                val dy = sin(angle) * arm
                drawLine(
                    flakeColor,
                    Offset(x - dx, y - dy),
                    Offset(x + dx, y + dy),
                    strokeWidth = stroke
                )

                for (sideIndex in 0..1) {
                    val side = if (sideIndex == 0) -1f else 1f
                    val tipX = x + dx * side
                    val tipY = y + dy * side
                    val branchAngleA = angle + PI.toFloat() * 0.78f
                    val branchAngleB = angle - PI.toFloat() * 0.78f
                    val branch = arm * 0.34f
                    drawLine(
                        flakeColor,
                        Offset(tipX, tipY),
                        Offset(
                            tipX - cos(branchAngleA) * branch * side,
                            tipY - sin(branchAngleA) * branch * side
                        ),
                        strokeWidth = stroke * 0.78f
                    )
                    drawLine(
                        flakeColor,
                        Offset(tipX, tipY),
                        Offset(
                            tipX - cos(branchAngleB) * branch * side,
                            tipY - sin(branchAngleB) * branch * side
                        ),
                        strokeWidth = stroke * 0.78f
                    )
                }
            }

            drawCircle(Color.White.copy(alpha = alpha), radius = stroke * 0.9f, center = Offset(x, y))

            if (storm && particle.radiusDp >= 1.1f) {
                val gustLength = 34.dp.toPx() + particle.driftDp.dp.toPx() * 3f
                drawLine(
                    Color(0xFFBBD8E8).copy(alpha = 0.24f),
                    Offset(x + gustLength, y - radius * 0.28f),
                    Offset(x - gustLength * 0.62f, y + radius * 0.28f),
                    strokeWidth = (radius * 0.38f).coerceAtLeast(0.7.dp.toPx())
                )
            }
        }

        // Broad, faint gusts make the connecting state read as a blizzard.
        if (storm) {
            for (gustIndex in 0 until 7) {
                val progress = (phase * 0.72f + gustIndex / 7f) % 1f
                val y = progress * size.height
                val x = ((gustIndex * 0.31f + phase * 0.68f) % 1f) * size.width
                drawLine(
                    Color(0xFFCAE0EC).copy(alpha = 0.17f),
                    Offset(x + 76.dp.toPx(), y - 8.dp.toPx()),
                    Offset(x - 34.dp.toPx(), y + 15.dp.toPx()),
                    strokeWidth = 1.4.dp.toPx()
                )
            }
        }
    }
}

/**
 * Seasonal wordmark treatment: a knitted cap and a layered, shaded snowdrift,
 * drawn with Compose primitives rather than raster assets.
 */
@Composable
fun WinterBrandWordmark(
    fontSize: TextUnit = 26.sp,
    accentFontSize: TextUnit = fontSize,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .wrapContentSize()
            .padding(top = 5.dp, bottom = 9.dp)
    ) {
        Row(
            modifier = Modifier.padding(bottom = 5.dp),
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
            val shadow = Path().apply {
                moveTo(0f, size.height - 4.dp.toPx())
                cubicTo(size.width * 0.22f, size.height - 1.dp.toPx(), size.width * 0.55f, size.height - 6.dp.toPx(), size.width, size.height - 2.dp.toPx())
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(shadow, Color(0xFF9FB8C8).copy(alpha = 0.42f))
            drawPath(snow, Color(0xFFDCEAF2))
            val highlight = Path().apply {
                moveTo(size.width * 0.04f, size.height - 5.dp.toPx())
                cubicTo(size.width * 0.24f, size.height - 10.dp.toPx(), size.width * 0.34f, size.height - 7.dp.toPx(), size.width * 0.49f, size.height - 8.dp.toPx())
                cubicTo(size.width * 0.69f, size.height - 10.dp.toPx(), size.width * 0.83f, size.height - 6.dp.toPx(), size.width * 0.98f, size.height - 8.dp.toPx())
            }
            drawPath(highlight, Color.White.copy(alpha = 0.92f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.1.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.95f), radius = 1.2.dp.toPx(), center = Offset(size.width * 0.78f, size.height - 5.dp.toPx()))
        }

        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 7.dp, y = (-5).dp)
                .size(width = 23.dp, height = 18.dp)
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


/** Snow accumulates at the base of the server card without hiding its label. */
fun Modifier.winterServerSnowdrift(isConnected: Boolean, isConnecting: Boolean): Modifier =
    drawBehind {
        if (isConnected || isConnecting) {
            val depth = size.height * if (isConnected) 0.54f else 0.20f
            val top = size.height - depth
            val shadow = Path().apply {
                moveTo(0f, top + depth * 0.30f)
                cubicTo(
                    size.width * 0.16f, top + depth * 0.08f,
                    size.width * 0.31f, top + depth * 0.43f,
                    size.width * 0.49f, top + depth * 0.16f
                )
                cubicTo(
                    size.width * 0.68f, top - depth * 0.08f,
                    size.width * 0.83f, top + depth * 0.34f,
                    size.width, top + depth * 0.10f
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            val drift = Path().apply {
                moveTo(0f, top + depth * 0.18f)
                cubicTo(
                    size.width * 0.17f, top - depth * 0.13f,
                    size.width * 0.30f, top + depth * 0.29f,
                    size.width * 0.49f, top + depth * 0.06f
                )
                cubicTo(
                    size.width * 0.68f, top - depth * 0.18f,
                    size.width * 0.83f, top + depth * 0.22f,
                    size.width, top + depth * 0.02f
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }

            drawPath(shadow, Color(0xFF8EABBF).copy(alpha = if (isConnected) 0.56f else 0.27f))
            drawPath(
                drift,
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF9FCFF).copy(alpha = if (isConnected) 0.98f else 0.78f),
                        Color(0xFFD8E8F1).copy(alpha = if (isConnected) 0.98f else 0.72f),
                        Color(0xFFB9D0DF).copy(alpha = if (isConnected) 0.94f else 0.60f)
                    ),
                    startY = top,
                    endY = size.height
                )
            )
            val ridge = Path().apply {
                moveTo(size.width * 0.03f, top + depth * 0.17f)
                cubicTo(
                    size.width * 0.18f, top - depth * 0.12f,
                    size.width * 0.31f, top + depth * 0.25f,
                    size.width * 0.49f, top + depth * 0.06f
                )
                cubicTo(
                    size.width * 0.68f, top - depth * 0.16f,
                    size.width * 0.82f, top + depth * 0.18f,
                    size.width * 0.97f, top + depth * 0.02f
                )
            }
            drawPath(
                ridge,
                Color.White.copy(alpha = if (isConnected) 0.96f else 0.72f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.25.dp.toPx())
            )
            drawCircle(
                Color.White.copy(alpha = 0.94f),
                radius = 1.4.dp.toPx(),
                center = Offset(size.width * 0.76f, top + depth * 0.12f)
            )
        }
    }

/** Lightweight vector flyby used only on sign-in and sign-up screens. */
@Composable
fun WinterSleighFlyby(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "winter-sleigh")
    val progress by transition.animateFloat(
        initialValue = -0.55f,
        targetValue = 1.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 13_500, easing = LinearEasing)
        ),
        label = "sleigh-flight"
    )
    Canvas(modifier = modifier) {
        val scale = (size.width / 340f).coerceAtMost(size.height / 58f).coerceAtLeast(0.45f)
        val x = progress * (size.width + 150f * scale) - 70f * scale
        val y = size.height * 0.48f
        val ink = Color(0xFFE7F3FA)
        val harness = Color(0xFF9CB6C8)
        if (x > -130f * scale && x < size.width + 130f * scale) {
            // Two compact reindeer silhouettes, kept deliberately graphic.
            for (index in 0..1) {
                val rx = x + index * 31f * scale
                drawOval(ink, Offset(rx, y - 5f * scale), Size(20f * scale, 9f * scale))
                drawCircle(ink, 4f * scale, Offset(rx + 18f * scale, y - 7f * scale))
                drawLine(ink, Offset(rx + 4f * scale, y + 1f * scale), Offset(rx + 1f * scale, y + 12f * scale), 1.5f * scale)
                drawLine(ink, Offset(rx + 13f * scale, y + 1f * scale), Offset(rx + 15f * scale, y + 12f * scale), 1.5f * scale)
                drawLine(ink, Offset(rx + 19f * scale, y - 10f * scale), Offset(rx + 22f * scale, y - 16f * scale), 1.2f * scale)
                drawLine(ink, Offset(rx + 22f * scale, y - 16f * scale), Offset(rx + 26f * scale, y - 18f * scale), 1.2f * scale)
                drawLine(ink, Offset(rx + 22f * scale, y - 16f * scale), Offset(rx + 20f * scale, y - 21f * scale), 1.2f * scale)
            }
            // Reins and a curved wooden sleigh.
            drawLine(harness, Offset(x + 49f * scale, y - 4f * scale), Offset(x + 70f * scale, y - 1f * scale), 1f * scale)
            val sleigh = Path().apply {
                moveTo(x + 66f * scale, y + 1f * scale)
                cubicTo(x + 77f * scale, y + 10f * scale, x + 104f * scale, y + 10f * scale, x + 112f * scale, y - 1f * scale)
                lineTo(x + 106f * scale, y + 3f * scale)
                cubicTo(x + 91f * scale, y + 12f * scale, x + 76f * scale, y + 8f * scale, x + 66f * scale, y + 1f * scale)
                close()
            }
            drawPath(sleigh, Color(0xFFD85C69))
            drawLine(Color(0xFFF1C7A1), Offset(x + 72f * scale, y + 10f * scale), Offset(x + 110f * scale, y + 10f * scale), 1.8f * scale)
            // Santa: red coat, face, hat and a small white beard.
            drawCircle(Color(0xFFD85C69), 7f * scale, Offset(x + 88f * scale, y - 8f * scale))
            drawCircle(Color(0xFFF1C7A1), 4.2f * scale, Offset(x + 88f * scale, y - 13f * scale))
            drawPath(Path().apply {
                moveTo(x + 83f * scale, y - 16f * scale)
                lineTo(x + 89f * scale, y - 25f * scale)
                lineTo(x + 95f * scale, y - 16f * scale)
                close()
            }, Color(0xFFD85C69))
            drawCircle(Color.White, 2f * scale, Offset(x + 95f * scale, y - 17f * scale))
            drawCircle(Color(0xFFF8FBFD), 3f * scale, Offset(x + 88f * scale, y - 7f * scale))
            // A pair of gifts falling behind the sleigh during the flyby.
            if (progress in 0.18f..1.08f) {
                val fall = ((progress - 0.18f) / 0.90f).coerceIn(0f, 1f)
                for (gift in 0..1) {
                    val gx = x - (10f + gift * 19f) * scale
                    val gy = y + (16f + fall * 34f + gift * 8f) * scale
                    drawRoundRect(if (gift == 0) Color(0xFFD85C69) else Color(0xFF2D9B83), Offset(gx, gy), Size(7f * scale, 6f * scale), CornerRadius(1f * scale))
                    drawLine(Color(0xFFFFE6B7), Offset(gx + 3.5f * scale, gy), Offset(gx + 3.5f * scale, gy + 6f * scale), 0.9f * scale)
                    drawLine(Color(0xFFFFE6B7), Offset(gx, gy + 2.5f * scale), Offset(gx + 7f * scale, gy + 2.5f * scale), 0.9f * scale)
                }
            }
        }
    }
}

private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}
