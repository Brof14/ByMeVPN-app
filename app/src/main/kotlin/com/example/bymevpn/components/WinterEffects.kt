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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.example.bymevpn.theme.AppColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class Snowflake(
    val x: Float,
    val offset: Float,
    val radiusDp: Float,
    val driftDp: Float,
    val alpha: Float,
    val speed: Float,
    val rotation: Float
)

/*
 * Fixed coordinates keep the snowfall deterministic and cheap to draw. The
 * larger foreground crystals are deliberately separated from the finer layer.
 */
private val Snowflakes = listOf(
    Snowflake(0.03f, 0.14f, 3.9f, 22f, 0.78f, 0.72f, 0.2f),
    Snowflake(0.10f, 0.72f, 2.8f, 14f, 0.58f, 1.08f, 1.4f),
    Snowflake(0.17f, 0.38f, 3.3f, 19f, 0.70f, 0.88f, 2.6f),
    Snowflake(0.25f, 0.91f, 2.5f, 13f, 0.54f, 0.78f, 3.3f),
    Snowflake(0.32f, 0.19f, 4.2f, 25f, 0.82f, 1.16f, 4.1f),
    Snowflake(0.40f, 0.62f, 2.9f, 16f, 0.62f, 0.84f, 5.2f),
    Snowflake(0.47f, 0.06f, 3.6f, 21f, 0.76f, 0.98f, 0.8f),
    Snowflake(0.54f, 0.47f, 2.7f, 15f, 0.57f, 0.76f, 2.1f),
    Snowflake(0.62f, 0.83f, 4.0f, 23f, 0.80f, 1.12f, 3.7f),
    Snowflake(0.69f, 0.29f, 3.0f, 17f, 0.64f, 0.91f, 4.8f),
    Snowflake(0.76f, 0.67f, 3.7f, 22f, 0.75f, 0.79f, 5.7f),
    Snowflake(0.84f, 0.11f, 4.3f, 26f, 0.84f, 1.06f, 1.1f),
    Snowflake(0.91f, 0.53f, 2.8f, 15f, 0.60f, 0.86f, 2.9f),
    Snowflake(0.97f, 0.95f, 3.5f, 20f, 0.73f, 1.13f, 4.4f),
    Snowflake(0.14f, 0.49f, 3.2f, 18f, 0.68f, 1.00f, 5.9f),
    Snowflake(0.29f, 0.77f, 3.8f, 23f, 0.78f, 0.87f, 1.8f),
    Snowflake(0.57f, 0.59f, 4.1f, 24f, 0.82f, 0.74f, 0.7f),
    Snowflake(0.73f, 0.15f, 3.1f, 18f, 0.67f, 1.04f, 2.0f),
    Snowflake(0.88f, 0.90f, 3.9f, 23f, 0.79f, 0.82f, 3.1f),
    Snowflake(0.05f, 0.32f, 2.6f, 15f, 0.56f, 0.95f, 4.6f),
    Snowflake(0.43f, 0.34f, 3.4f, 20f, 0.72f, 1.10f, 5.5f),
    Snowflake(0.80f, 0.42f, 2.7f, 15f, 0.59f, 0.90f, 1.2f)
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
            animation = tween(durationMillis = 17_000, easing = LinearEasing)
        ),
        label = "snowfall-phase"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val cycle = 2f * PI.toFloat()
        for (flake in Snowflakes) {
            val progress = (phase * flake.speed + flake.offset) % 1f
            val radius = flake.radiusDp.dp.toPx()
            val drift = sin(phase * cycle * 0.72f + flake.rotation) * flake.driftDp.dp.toPx()
            val x = flake.x * size.width + drift - progress * 5.dp.toPx()
            val y = progress * (size.height + radius * 2.5f) - radius
            val crystalColor = Color(0xFFF5FAFF).copy(alpha = flake.alpha)
            val rotation = flake.rotation + phase * cycle * (0.10f + flake.speed * 0.035f)

            // A soft halo gives near flakes depth without reducing the crystal to a dot.
            drawCircle(
                color = Color(0xFFDCEEFF).copy(alpha = flake.alpha * 0.10f),
                radius = radius * 2.0f,
                center = Offset(x, y)
            )
            drawCrystalSnowflake(
                center = Offset(x, y),
                radius = radius,
                rotation = rotation,
                color = crystalColor,
                stroke = 0.62.dp.toPx()
            )
        }
    }
}

/** Draws six radial arms and forked branches, with a fine crystalline centre. */
private fun DrawScope.drawCrystalSnowflake(
    center: Offset,
    radius: Float,
    rotation: Float,
    color: Color,
    stroke: Float
) {
    val arm = radius * 2.75f
    for (armIndex in 0 until 6) {
        val angle = rotation + armIndex * (PI.toFloat() / 3f)
        val ux = cos(angle)
        val uy = sin(angle)
        val tip = Offset(center.x + ux * arm, center.y + uy * arm)
        drawLine(
            color = color,
            start = center,
            end = tip,
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )

        val fork = Offset(center.x + ux * arm * 0.54f, center.y + uy * arm * 0.54f)
        val branchLength = arm * 0.39f
        for (side in listOf(-1f, 1f)) {
            val branchAngle = angle + side * 0.88f
            val branchEnd = Offset(
                fork.x + cos(branchAngle) * branchLength,
                fork.y + sin(branchAngle) * branchLength
            )
            drawLine(
                color = color,
                start = fork,
                end = branchEnd,
                strokeWidth = stroke * 0.82f,
                cap = StrokeCap.Round
            )
        }
    }

    drawCircle(
        color = Color.White.copy(alpha = color.alpha * 0.92f),
        radius = stroke * 1.45f,
        center = center
    )
}

/**
 * Winter wordmark with a raised snow shelf at its baseline. The accent is a
 * brighter ice-cyan; the snow is layered with a blue shaded underside and rim.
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
            .padding(top = 5.dp, bottom = 10.dp)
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
                color = Color(0xFF67D9EC),
                fontSize = accentFontSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.9).sp
            )
        }

        Canvas(modifier = Modifier.matchParentSize()) {
            val ridgeY = size.height - 12.dp.toPx()
            val underside = Path().apply {
                moveTo(0f, ridgeY + 3.dp.toPx())
                cubicTo(
                    size.width * 0.18f, ridgeY + 6.dp.toPx(),
                    size.width * 0.31f, ridgeY + 3.dp.toPx(),
                    size.width * 0.47f, ridgeY + 5.dp.toPx()
                )
                cubicTo(
                    size.width * 0.68f, ridgeY + 2.dp.toPx(),
                    size.width * 0.83f, ridgeY + 6.dp.toPx(),
                    size.width, ridgeY + 3.dp.toPx()
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            val snow = Path().apply {
                moveTo(0f, ridgeY + 2.dp.toPx())
                cubicTo(
                    size.width * 0.13f, ridgeY - 1.dp.toPx(),
                    size.width * 0.24f, ridgeY + 3.dp.toPx(),
                    size.width * 0.39f, ridgeY
                )
                cubicTo(
                    size.width * 0.53f, ridgeY - 5.dp.toPx(),
                    size.width * 0.68f, ridgeY + 2.dp.toPx(),
                    size.width * 0.81f, ridgeY - 1.dp.toPx()
                )
                cubicTo(
                    size.width * 0.89f, ridgeY - 3.dp.toPx(),
                    size.width * 0.95f, ridgeY + 1.dp.toPx(),
                    size.width, ridgeY - 1.dp.toPx()
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(underside, Color(0xFF8DAABD).copy(alpha = 0.55f))
            drawPath(
                snow,
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF),
                        Color(0xFFE7F2F9),
                        Color(0xFFC5D9E7)
                    ),
                    startY = ridgeY - 5.dp.toPx(),
                    endY = size.height
                )
            )
            val highlight = Path().apply {
                moveTo(size.width * 0.04f, ridgeY + 1.dp.toPx())
                cubicTo(
                    size.width * 0.16f, ridgeY - 2.dp.toPx(),
                    size.width * 0.28f, ridgeY + 1.dp.toPx(),
                    size.width * 0.41f, ridgeY - 1.dp.toPx()
                )
                cubicTo(
                    size.width * 0.57f, ridgeY - 6.dp.toPx(),
                    size.width * 0.75f, ridgeY + 1.dp.toPx(),
                    size.width * 0.96f, ridgeY - 2.dp.toPx()
                )
            }
            drawPath(
                highlight,
                Color.White.copy(alpha = 0.98f),
                style = Stroke(width = 1.25.dp.toPx())
            )
            drawCircle(
                Color.White.copy(alpha = 0.96f),
                radius = 1.8.dp.toPx(),
                center = Offset(size.width * 0.76f, ridgeY - 2.dp.toPx())
            )
        }

        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 7.dp, y = (-5).dp)
                .size(width = 23.dp, height = 18.dp)
        ) {
            val capShadow = Path().apply {
                moveTo(size.width * 0.08f, size.height * 0.78f)
                cubicTo(
                    size.width * 0.15f, size.height * 0.38f,
                    size.width * 0.42f, size.height * 0.08f,
                    size.width * 0.68f, size.height * 0.22f
                )
                cubicTo(
                    size.width * 0.87f, size.height * 0.33f,
                    size.width * 0.86f, size.height * 0.57f,
                    size.width * 0.95f, size.height * 0.78f
                )
                close()
            }
            drawPath(capShadow, Color(0xFF862F3C).copy(alpha = 0.85f))
            drawPath(
                capShadow,
                Brush.linearGradient(
                    colors = listOf(Color(0xFFFF7580), Color(0xFFB92F45)),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
            )
            drawRoundRect(
                color = Color(0xFFB9C9D4),
                topLeft = Offset(size.width * 0.06f, size.height * 0.65f),
                size = Size(size.width * 0.88f, size.height * 0.23f),
                cornerRadius = CornerRadius(size.height * 0.12f)
            )
            drawRoundRect(
                color = Color(0xFFF7FBFF),
                topLeft = Offset(size.width * 0.06f, size.height * 0.61f),
                size = Size(size.width * 0.88f, size.height * 0.20f),
                cornerRadius = CornerRadius(size.height * 0.10f)
            )
            drawCircle(
                color = Color(0xFFF7FBFF),
                radius = size.height * 0.18f,
                center = Offset(size.width * 0.72f, size.height * 0.18f)
            )
        }
    }
}

/** Small warm-white and red/green bulbs under the logo. */
@Composable
fun WinterGarland(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "winter-garland")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_600, easing = LinearEasing)
        ),
        label = "garland-glow"
    )

    Canvas(modifier = modifier) {
        val colors = listOf(
            Color(0xFFFFD27A),
            Color(0xFFFF777B),
            Color(0xFF70D8AE),
            Color(0xFF75BDF2),
            Color(0xFFFFD27A),
            Color(0xFFFF777B)
        )
        val left = 5.dp.toPx()
        val right = size.width - 5.dp.toPx()
        val drop = size.height * 0.68f
        val cable = Path().apply {
            moveTo(left, 1.dp.toPx())
            cubicTo(
                size.width * 0.24f, drop,
                size.width * 0.70f, drop,
                right, 1.dp.toPx()
            )
        }
        drawPath(
            cable,
            Color(0xFF8D8069).copy(alpha = 0.82f),
            style = Stroke(width = 1.1.dp.toPx())
        )

        for (index in colors.indices) {
            val t = (index + 0.12f) / (colors.size - 1f + 0.24f)
            val x = left + (right - left) * t
            val y = size.height * 0.10f + sin(t * PI.toFloat()) * (drop - size.height * 0.10f)
            val pulse = 0.70f + 0.30f * sin(phase + index * 1.1f)
            val bulb = colors[index]
            drawRoundRect(
                Color(0xFFB5A17A),
                topLeft = Offset(x - 1.0.dp.toPx(), y - 2.4.dp.toPx()),
                size = Size(2.dp.toPx(), 3.dp.toPx()),
                cornerRadius = CornerRadius(0.8.dp.toPx())
            )
            drawCircle(
                bulb.copy(alpha = 0.15f * pulse),
                radius = 5.4.dp.toPx(),
                center = Offset(x, y + 1.4.dp.toPx())
            )
            drawCircle(
                bulb.copy(alpha = 0.92f * pulse),
                radius = 2.05.dp.toPx(),
                center = Offset(x, y + 1.4.dp.toPx())
            )
            drawCircle(
                Color.White.copy(alpha = 0.78f * pulse),
                radius = 0.65.dp.toPx(),
                center = Offset(x - 0.55.dp.toPx(), y + 0.72.dp.toPx())
            )
        }
    }
}

/**
 * A shallow snow bank at the bottom of the server tile. Its height is limited
 * so server, country, protocol and latency remain easy to read.
 */
fun Modifier.winterServerSnowdrift(isConnected: Boolean, isConnecting: Boolean): Modifier =
    drawBehind {
        if (isConnected || isConnecting) {
            val depth = size.height * if (isConnected) 0.24f else 0.10f
            val top = size.height - depth
            val shadow = Path().apply {
                moveTo(0f, top + depth * 0.30f)
                cubicTo(
                    size.width * 0.18f, top + depth * 0.10f,
                    size.width * 0.31f, top + depth * 0.40f,
                    size.width * 0.50f, top + depth * 0.20f
                )
                cubicTo(
                    size.width * 0.70f, top - depth * 0.08f,
                    size.width * 0.84f, top + depth * 0.35f,
                    size.width, top + depth * 0.12f
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            val drift = Path().apply {
                moveTo(0f, top + depth * 0.17f)
                cubicTo(
                    size.width * 0.18f, top - depth * 0.08f,
                    size.width * 0.34f, top + depth * 0.23f,
                    size.width * 0.51f, top + depth * 0.06f
                )
                cubicTo(
                    size.width * 0.69f, top - depth * 0.12f,
                    size.width * 0.84f, top + depth * 0.18f,
                    size.width, top + depth * 0.02f
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(shadow, Color(0xFF7F9EAF).copy(alpha = if (isConnected) 0.32f else 0.15f))
            drawPath(
                drift,
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFF9FCFF).copy(alpha = if (isConnected) 0.90f else 0.58f),
                        Color(0xFFD8E8F1).copy(alpha = if (isConnected) 0.88f else 0.54f),
                        Color(0xFFB9D0DF).copy(alpha = if (isConnected) 0.84f else 0.48f)
                    ),
                    startY = top,
                    endY = size.height
                )
            )
            val ridge = Path().apply {
                moveTo(size.width * 0.04f, top + depth * 0.15f)
                cubicTo(
                    size.width * 0.19f, top - depth * 0.08f,
                    size.width * 0.34f, top + depth * 0.20f,
                    size.width * 0.50f, top + depth * 0.05f
                )
                cubicTo(
                    size.width * 0.69f, top - depth * 0.12f,
                    size.width * 0.82f, top + depth * 0.14f,
                    size.width * 0.96f, top + depth * 0.02f
                )
            }
            drawPath(
                ridge,
                Color.White.copy(alpha = if (isConnected) 0.90f else 0.64f),
                style = Stroke(width = 1.1.dp.toPx())
            )
        }
    }

/** A short strand with small, restrained bulbs along the server tile's top edge. */
fun Modifier.winterGarlandTrim(): Modifier = drawWithContent {
    drawContent()
    val left = 14.dp.toPx()
    val right = size.width - 14.dp.toPx()
    val dip = 11.dp.toPx()
    val cable = Path().apply {
        moveTo(left, 5.dp.toPx())
        cubicTo(
            size.width * 0.27f, dip,
            size.width * 0.71f, dip,
            right, 5.dp.toPx()
        )
    }
    drawPath(
        cable,
        Color(0xFF8C7A5D).copy(alpha = 0.78f),
        style = Stroke(width = 0.9.dp.toPx())
    )

    val bulbs = listOf(
        Color(0xFFFFCE72),
        Color(0xFFFF777B),
        Color(0xFF6ED7A9),
        Color(0xFF76BDF0),
        Color(0xFFFFCE72),
        Color(0xFFFF777B),
        Color(0xFF6ED7A9),
        Color(0xFF76BDF0)
    )
    bulbs.forEachIndexed { index, bulb ->
        val t = (index + 0.18f) / (bulbs.size - 1f + 0.36f)
        val x = left + (right - left) * t
        val y = 5.dp.toPx() + sin(t * PI.toFloat()) * (dip - 5.dp.toPx())
        drawCircle(
            bulb.copy(alpha = 0.12f),
            radius = 4.dp.toPx(),
            center = Offset(x, y + 1.dp.toPx())
        )
        drawCircle(
            bulb.copy(alpha = 0.92f),
            radius = 1.75.dp.toPx(),
            center = Offset(x, y + 1.dp.toPx())
        )
    }
}

/** Detailed vector flyby, only mounted in the authentication brand panel. */
@Composable
fun WinterSleighFlyby(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "winter-sleigh")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9_200, easing = LinearEasing)
        ),
        label = "sleigh-flight"
    )

    Canvas(modifier = modifier) {
        val scale = (size.width / 330f).coerceAtMost(size.height / 88f).coerceAtLeast(0.55f)
        val travelWidth = size.width + 560f * scale
        val x = -280f * scale + progress * travelWidth
        val y = size.height * 0.50f + sin(progress * PI.toFloat() * 4f) * 1.8.dp.toPx()

        // Three reindeer with separate bodies, necks, legs, antlers and harness.
        for (index in 0..2) {
            val deerX = x + index * 37f * scale
            val deerScale = scale * (if (index == 2) 0.94f else 1f)
            drawReindeer(
                x = deerX,
                y = y,
                scale = deerScale,
                gait = progress * PI.toFloat() * 22f + index * 1.4f,
                isLeader = index == 0
            )
        }

        // Reins and the front attachment.
        drawLine(
            Color(0xFFD8C39C),
            Offset(x + 99f * scale, y - 3f * scale),
            Offset(x + 143f * scale, y - 6f * scale),
            strokeWidth = 1.25f * scale,
            cap = StrokeCap.Round
        )
        drawLine(
            Color(0xFFD8C39C),
            Offset(x + 105f * scale, y + 2f * scale),
            Offset(x + 146f * scale, y + 2f * scale),
            strokeWidth = 1.0f * scale,
            cap = StrokeCap.Round
        )

        drawSleighAndSanta(x = x + 136f * scale, y = y, scale = scale)

        // Each gift leaves the sleigh at a separate point and falls behind it.
        val giftStarts = listOf(0.20f, 0.43f, 0.66f)
        val giftColors = listOf(Color(0xFFD84C5C), Color(0xFF2C9B78), Color(0xFFE5B64C))
        giftStarts.forEachIndexed { index, start ->
            val duration = 0.30f
            if (progress in start..(start + duration)) {
                val fall = ((progress - start) / duration).coerceIn(0f, 1f)
                val spawnX = -280f * scale + start * travelWidth + (153f + index * 7f) * scale
                val giftY = y + (23f + fall * 54f + index * 3f) * scale
                drawGift(spawnX, giftY, scale * 0.86f, giftColors[index])
            }
        }
    }
}

private fun DrawScope.drawReindeer(
    x: Float,
    y: Float,
    scale: Float,
    gait: Float,
    isLeader: Boolean
) {
    val bodyBrush = Brush.linearGradient(
        colors = listOf(Color(0xFFE5B578), Color(0xFF976033), Color(0xFF694126)),
        start = Offset(x, y - 12f * scale),
        end = Offset(x + 35f * scale, y + 15f * scale)
    )
    drawOval(
        bodyBrush,
        topLeft = Offset(x, y - 10f * scale),
        size = Size(29f * scale, 14f * scale)
    )
    drawOval(
        Color(0xFFEBCB9B).copy(alpha = 0.88f),
        topLeft = Offset(x + 7f * scale, y - 2f * scale),
        size = Size(16f * scale, 5f * scale)
    )

    val neck = Path().apply {
        moveTo(x + 20f * scale, y - 7f * scale)
        cubicTo(
            x + 24f * scale, y - 18f * scale,
            x + 27f * scale, y - 19f * scale,
            x + 31f * scale, y - 14f * scale
        )
        lineTo(x + 29f * scale, y - 3f * scale)
        lineTo(x + 22f * scale, y + 1f * scale)
        close()
    }
    drawPath(neck, bodyBrush)
    drawOval(
        Color(0xFFDDB27A),
        topLeft = Offset(x + 27f * scale, y - 20f * scale),
        size = Size(10f * scale, 9f * scale)
    )
    drawCircle(
        Color(0xFF392A24),
        radius = 0.72f * scale,
        center = Offset(x + 34f * scale, y - 16f * scale)
    )
    drawCircle(
        if (isLeader) Color(0xFFFF4F55) else Color(0xFF75412B),
        radius = if (isLeader) 2.1f * scale else 1.1f * scale,
        center = Offset(x + 37f * scale, y - 14f * scale)
    )
    drawLine(
        Color(0xFFB78D5A),
        Offset(x + 29f * scale, y - 22f * scale),
        Offset(x + 26f * scale, y - 30f * scale),
        strokeWidth = 1.65f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        Color(0xFFB78D5A),
        Offset(x + 26f * scale, y - 30f * scale),
        Offset(x + 21f * scale, y - 33f * scale),
        strokeWidth = 1.45f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        Color(0xFFB78D5A),
        Offset(x + 26f * scale, y - 30f * scale),
        Offset(x + 28f * scale, y - 35f * scale),
        strokeWidth = 1.35f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        Color(0xFFB78D5A),
        Offset(x + 34f * scale, y - 21f * scale),
        Offset(x + 38f * scale, y - 28f * scale),
        strokeWidth = 1.55f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        Color(0xFFB78D5A),
        Offset(x + 38f * scale, y - 28f * scale),
        Offset(x + 43f * scale, y - 31f * scale),
        strokeWidth = 1.35f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        Color(0xFFB78D5A),
        Offset(x + 38f * scale, y - 28f * scale),
        Offset(x + 37f * scale, y - 34f * scale),
        strokeWidth = 1.25f * scale,
        cap = StrokeCap.Round
    )

    for (legIndex in 0..3) {
        val hipX = x + if (legIndex < 2) 7f * scale else 21f * scale
        val hipY = y + 1f * scale
        val swing = sin(gait + legIndex * PI.toFloat()) * 4f * scale
        val knee = Offset(hipX + swing, y + 7f * scale)
        val hoof = Offset(hipX - swing * 0.65f, y + 13f * scale)
        drawLine(
            Color(0xFF94613A),
            Offset(hipX, hipY),
            knee,
            strokeWidth = 1.75f * scale,
            cap = StrokeCap.Round
        )
        drawLine(
            Color(0xFF94613A),
            knee,
            hoof,
            strokeWidth = 1.5f * scale,
            cap = StrokeCap.Round
        )
        drawLine(
            Color(0xFF443229),
            hoof,
            Offset(hoof.x + 2.8f * scale, hoof.y),
            strokeWidth = 1.6f * scale,
            cap = StrokeCap.Round
        )
    }

    val tail = Path().apply {
        moveTo(x + 1f * scale, y - 5f * scale)
        cubicTo(
            x - 4f * scale, y - 9f * scale,
            x - 5f * scale, y - 2f * scale,
            x - 2f * scale, y
        )
    }
    drawPath(
        tail,
        Color(0xFFB8844C),
        style = Stroke(width = 1.6f * scale, cap = StrokeCap.Round)
    )
}

/** Draws the sleigh, runner, present sack and Santa as a single readable silhouette. */
private fun DrawScope.drawSleighAndSanta(x: Float, y: Float, scale: Float) {
    val runner = Path().apply {
        moveTo(x + 2f * scale, y + 18f * scale)
        cubicTo(
            x + 19f * scale, y + 29f * scale,
            x + 67f * scale, y + 30f * scale,
            x + 85f * scale, y + 17f * scale
        )
        cubicTo(
            x + 92f * scale, y + 12f * scale,
            x + 87f * scale, y + 9f * scale,
            x + 80f * scale, y + 13f * scale
        )
    }
    drawPath(
        runner,
        Color(0xFFE9C47D),
        style = Stroke(width = 2.3f * scale, cap = StrokeCap.Round)
    )

    val sleigh = Path().apply {
        moveTo(x + 5f * scale, y + 1f * scale)
        cubicTo(
            x + 14f * scale, y - 13f * scale,
            x + 32f * scale, y - 13f * scale,
            x + 47f * scale, y - 5f * scale
        )
        lineTo(x + 75f * scale, y - 2f * scale)
        cubicTo(
            x + 81f * scale, y + 7f * scale,
            x + 67f * scale, y + 16f * scale,
            x + 45f * scale, y + 14f * scale
        )
        lineTo(x + 16f * scale, y + 11f * scale)
        close()
    }
    drawPath(
        sleigh,
        Brush.linearGradient(
            colors = listOf(Color(0xFFF56B70), Color(0xFFC52F46), Color(0xFF84243B)),
            start = Offset(x + 6f * scale, y - 10f * scale),
            end = Offset(x + 74f * scale, y + 14f * scale)
        )
    )
    drawPath(
        sleigh,
        Color(0xFFFFD58B),
        style = Stroke(width = 1.0f * scale)
    )
    drawLine(
        Color(0xFFECC77F),
        Offset(x + 8f * scale, y + 8f * scale),
        Offset(x + 70f * scale, y + 9f * scale),
        strokeWidth = 1.0f * scale
    )

    // A tied sack behind Santa makes the sleigh silhouette distinct.
    drawOval(
        Brush.linearGradient(
            colors = listOf(Color(0xFFD7B17A), Color(0xFF8E6846)),
            start = Offset(x + 53f * scale, y - 23f * scale),
            end = Offset(x + 75f * scale, y + 2f * scale)
        ),
        topLeft = Offset(x + 52f * scale, y - 24f * scale),
        size = Size(23f * scale, 25f * scale)
    )
    drawLine(
        Color(0xFFFFD88E),
        Offset(x + 60f * scale, y - 21f * scale),
        Offset(x + 69f * scale, y - 20f * scale),
        strokeWidth = 2.1f * scale,
        cap = StrokeCap.Round
    )

    // Santa's coat, belt, arm and mitten.
    drawRoundRect(
        Brush.linearGradient(
            colors = listOf(Color(0xFFFF7479), Color(0xFFC52F46)),
            start = Offset(x + 30f * scale, y - 20f * scale),
            end = Offset(x + 55f * scale, y + 9f * scale)
        ),
        topLeft = Offset(x + 30f * scale, y - 20f * scale),
        size = Size(26f * scale, 29f * scale),
        cornerRadius = CornerRadius(7f * scale)
    )
    drawRoundRect(
        Color(0xFFFFE6B2),
        topLeft = Offset(x + 32f * scale, y + 1f * scale),
        size = Size(22f * scale, 3.2f * scale),
        cornerRadius = CornerRadius(1.3f * scale)
    )
    drawRoundRect(
        Color(0xFFB88A47),
        topLeft = Offset(x + 41f * scale, y + 1.1f * scale),
        size = Size(5f * scale, 3f * scale),
        cornerRadius = CornerRadius(1f * scale)
    )
    drawLine(
        Color(0xFFCB4050),
        Offset(x + 31f * scale, y - 12f * scale),
        Offset(x + 22f * scale, y - 1f * scale),
        strokeWidth = 5.0f * scale,
        cap = StrokeCap.Round
    )
    drawCircle(
        Color(0xFFFFD1AF),
        radius = 3.5f * scale,
        center = Offset(x + 21f * scale, y - 1f * scale)
    )

    // Face, beard and moustache are separate shapes, not a featureless circle.
    drawCircle(
        Color(0xFFF3C59D),
        radius = 10.1f * scale,
        center = Offset(x + 43f * scale, y - 23f * scale)
    )
    val beard = Path().apply {
        moveTo(x + 35f * scale, y - 18f * scale)
        cubicTo(
            x + 29f * scale, y - 14f * scale,
            x + 33f * scale, y - 5f * scale,
            x + 39f * scale, y - 5f * scale
        )
        cubicTo(
            x + 42f * scale, y + 1f * scale,
            x + 48f * scale, y - 2f * scale,
            x + 49f * scale, y - 6f * scale
        )
        cubicTo(
            x + 57f * scale, y - 10f * scale,
            x + 54f * scale, y - 17f * scale,
            x + 50f * scale, y - 18f * scale
        )
        cubicTo(
            x + 46f * scale, y - 13f * scale,
            x + 39f * scale, y - 13f * scale,
            x + 35f * scale, y - 18f * scale
        )
        close()
    }
    drawPath(
        beard,
        Brush.linearGradient(
            colors = listOf(Color.White, Color(0xFFE4ECF2), Color(0xFFB8C8D4)),
            start = Offset(x + 35f * scale, y - 19f * scale),
            end = Offset(x + 54f * scale, y - 2f * scale)
        )
    )
    drawOval(
        Color(0xFFFFFFFF),
        topLeft = Offset(x + 35f * scale, y - 14f * scale),
        size = Size(9f * scale, 5f * scale)
    )
    drawOval(
        Color(0xFFFFFFFF),
        topLeft = Offset(x + 43f * scale, y - 14f * scale),
        size = Size(9f * scale, 5f * scale)
    )
    drawCircle(
        Color(0xFF49352D),
        radius = 0.85f * scale,
        center = Offset(x + 40f * scale, y - 25f * scale)
    )
    drawCircle(
        Color(0xFF49352D),
        radius = 0.85f * scale,
        center = Offset(x + 47f * scale, y - 25f * scale)
    )
    drawCircle(
        Color(0xFFB96B59),
        radius = 1.2f * scale,
        center = Offset(x + 43f * scale, y - 21f * scale)
    )

    // Folded red hat, white fur and pom-pom.
    val hat = Path().apply {
        moveTo(x + 34f * scale, y - 29f * scale)
        cubicTo(
            x + 36f * scale, y - 40f * scale,
            x + 49f * scale, y - 43f * scale,
            x + 55f * scale, y - 33f * scale
        )
        lineTo(x + 51f * scale, y - 29f * scale)
        cubicTo(
            x + 46f * scale, y - 32f * scale,
            x + 40f * scale, y - 32f * scale,
            x + 34f * scale, y - 29f * scale
        )
        close()
    }
    drawPath(
        hat,
        Brush.linearGradient(
            colors = listOf(Color(0xFFFF7479), Color(0xFFC32D43)),
            start = Offset(x + 35f * scale, y - 41f * scale),
            end = Offset(x + 56f * scale, y - 27f * scale)
        )
    )
    drawRoundRect(
        Color(0xFFF7FBFF),
        topLeft = Offset(x + 32f * scale, y - 31f * scale),
        size = Size(22f * scale, 4.8f * scale),
        cornerRadius = CornerRadius(2.4f * scale)
    )
    drawCircle(
        Color(0xFFF7FBFF),
        radius = 3.3f * scale,
        center = Offset(x + 55f * scale, y - 34f * scale)
    )
}

private fun DrawScope.drawGift(x: Float, y: Float, scale: Float, color: Color) {
    val width = 10f * scale
    val height = 9f * scale
    drawRoundRect(
        color,
        topLeft = Offset(x, y),
        size = Size(width, height),
        cornerRadius = CornerRadius(1.8f * scale)
    )
    drawRoundRect(
        Color(0xFFFFE4A8),
        topLeft = Offset(x + width * 0.43f, y),
        size = Size(width * 0.14f, height),
        cornerRadius = CornerRadius(0.5f * scale)
    )
    drawRoundRect(
        Color(0xFFFFE4A8),
        topLeft = Offset(x, y + height * 0.40f),
        size = Size(width, height * 0.14f),
        cornerRadius = CornerRadius(0.5f * scale)
    )
    val bow = Path().apply {
        moveTo(x + width * 0.50f, y)
        cubicTo(
            x + width * 0.17f, y - height * 0.45f,
            x + width * 0.10f, y - height * 0.05f,
            x + width * 0.50f, y + height * 0.10f
        )
        cubicTo(
            x + width * 0.90f, y - height * 0.05f,
            x + width * 0.83f, y - height * 0.45f,
            x + width * 0.50f, y
        )
    }
    drawPath(
        bow,
        Color(0xFFFFE4A8),
        style = Stroke(width = 1.0f * scale, cap = StrokeCap.Round)
    )
}

private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}
