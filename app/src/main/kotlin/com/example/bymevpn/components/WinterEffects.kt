package com.example.bymevpn.components

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.drawscope.rotate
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

private data class SnowParticle(
    val xFraction: Float,
    val startOffset: Float,
    val radiusDp: Float,
    val driftDp: Float,
    val alpha: Float,
    val fallSpeedDpPerSecond: Float,
    val initialRotation: Float,
    val spinRadiansPerSecond: Float,
    val swayFrequency: Float
)

/*
 * A small number of fine flakes keeps the winter mood in the background.
 * Distinct fall speeds, phases and rotation directions avoid a synchronized loop.
 */
private val SnowParticles = listOf(
    SnowParticle(0.06f, 0.08f, 1.15f, 5.0f, 0.17f, 18f, 0.2f, 0.26f, 0.28f),
    SnowParticle(0.17f, 0.71f, 0.95f, 6.5f, 0.13f, 23f, 1.4f, -0.31f, 0.22f),
    SnowParticle(0.28f, 0.36f, 1.35f, 4.5f, 0.18f, 16f, 2.6f, 0.22f, 0.31f),
    SnowParticle(0.39f, 0.91f, 0.90f, 7.0f, 0.12f, 25f, 3.3f, -0.24f, 0.25f),
    SnowParticle(0.51f, 0.19f, 1.20f, 5.5f, 0.16f, 20f, 4.1f, 0.29f, 0.20f),
    SnowParticle(0.62f, 0.62f, 1.00f, 6.0f, 0.12f, 22f, 5.2f, -0.20f, 0.27f),
    SnowParticle(0.73f, 0.05f, 1.30f, 4.0f, 0.17f, 17f, 0.8f, 0.25f, 0.23f),
    SnowParticle(0.84f, 0.48f, 0.90f, 6.5f, 0.13f, 24f, 2.1f, -0.28f, 0.30f),
    SnowParticle(0.94f, 0.82f, 1.20f, 5.0f, 0.16f, 19f, 3.7f, 0.21f, 0.24f),
    SnowParticle(0.12f, 0.43f, 1.00f, 7.0f, 0.11f, 21f, 5.9f, -0.23f, 0.29f),
    SnowParticle(0.47f, 0.77f, 1.25f, 4.5f, 0.15f, 18f, 1.8f, 0.27f, 0.21f),
    SnowParticle(0.79f, 0.29f, 0.95f, 6.0f, 0.12f, 26f, 3.1f, -0.22f, 0.26f)
)

private const val SNOW_FRAME_INTERVAL_NANOS = 33_333_333L

@Composable
fun WinterSnowfall(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = remember(context) { context.findLifecycleOwner() }
    var isForeground by remember(lifecycleOwner) {
        mutableStateOf(
            lifecycleOwner?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true
        )
    }
    var elapsedSeconds by remember(lifecycleOwner) { mutableFloatStateOf(0f) }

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

    LaunchedEffect(isForeground) {
        if (isForeground) {
            var previousFrameNanos = 0L
            while (true) {
                val frameNanos = withFrameNanos { it }
                if (previousFrameNanos == 0L) {
                    previousFrameNanos = frameNanos
                } else if (frameNanos - previousFrameNanos >= SNOW_FRAME_INTERVAL_NANOS) {
                    elapsedSeconds += (frameNanos - previousFrameNanos) / 1_000_000_000f
                    previousFrameNanos = frameNanos
                }
            }
        }
    }

    if (isForeground) {
        WinterSnowCanvas(modifier = modifier, elapsedSeconds = elapsedSeconds)
    }
}

@Composable
private fun WinterSnowCanvas(modifier: Modifier, elapsedSeconds: Float) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val densityScale = density
        val travelHeight = size.height + 28.dp.toPx()
        val topOffset = 14.dp.toPx()

        for (flake in SnowParticles) {
            val distance = flake.startOffset * travelHeight +
                elapsedSeconds * flake.fallSpeedDpPerSecond * densityScale
            val y = distance % travelHeight - topOffset
            val sway = sin(elapsedSeconds * flake.swayFrequency + flake.initialRotation) *
                flake.driftDp * densityScale
            val x = flake.xFraction * size.width + sway
            val rotation = flake.initialRotation +
                elapsedSeconds * flake.spinRadiansPerSecond
            val radius = flake.radiusDp.dp.toPx()

            drawFineSnowflake(
                center = Offset(x, y),
                radius = radius,
                rotation = rotation,
                color = Color(0xFFEAF4FC).copy(alpha = flake.alpha),
                stroke = 0.42.dp.toPx()
            )
        }
    }
}

/** Fine six-armed flakes; no halo, glow or oversized foreground crystals. */
private fun DrawScope.drawFineSnowflake(
    center: Offset,
    radius: Float,
    rotation: Float,
    color: Color,
    stroke: Float
) {
    for (armIndex in 0 until 3) {
        val angle = rotation + armIndex * (PI.toFloat() / 3f)
        val dx = cos(angle) * radius * 1.45f
        val dy = sin(angle) * radius * 1.45f
        drawLine(
            color = color,
            start = Offset(center.x - dx, center.y - dy),
            end = Offset(center.x + dx, center.y + dy),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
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
    Row(
        modifier = modifier,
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
}

/**
 * A quiet outline of warm lights around the complete server tile.
 * Static bulbs avoid a perpetual animation and keep the card readable.
 */
fun Modifier.winterGarlandTrim(): Modifier = drawWithContent {
    drawContent()

    val inset = 4.dp.toPx()
    val cardWidth = (size.width - inset * 2f).coerceAtLeast(0f)
    val cardHeight = (size.height - inset * 2f).coerceAtLeast(0f)
    val topLeft = Offset(inset, inset)
    val cardSize = Size(cardWidth, cardHeight)
    val corner = CornerRadius(17.dp.toPx())

    drawRoundRect(
        color = Color(0xFF9B9A78).copy(alpha = 0.20f),
        topLeft = topLeft,
        size = cardSize,
        cornerRadius = corner,
        style = Stroke(width = 0.8.dp.toPx())
    )

    val bulbs = listOf(
        Triple(0.17f, 0.035f, Color(0xFFE8C98F)),
        Triple(0.43f, 0.025f, Color(0xFFD8B77E)),
        Triple(0.72f, 0.035f, Color(0xFFE6C68B)),
        Triple(0.965f, 0.29f, Color(0xFFB96D69)),
        Triple(0.965f, 0.72f, Color(0xFFD8B77E)),
        Triple(0.78f, 0.965f, Color(0xFFE8C98F)),
        Triple(0.47f, 0.975f, Color(0xFF789B82)),
        Triple(0.17f, 0.965f, Color(0xFFD8B77E)),
        Triple(0.035f, 0.69f, Color(0xFFE6C68B)),
        Triple(0.035f, 0.31f, Color(0xFF789B82))
    )
    val bulbRadius = 1.15.dp.toPx()
    bulbs.forEach { (xFraction, yFraction, color) ->
        drawCircle(
            color = color.copy(alpha = 0.68f),
            radius = bulbRadius,
            center = Offset(
                inset + cardWidth * xFraction,
                inset + cardHeight * yFraction
            )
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
        val y = size.height * 0.50f + sin(progress * PI.toFloat() * 4f) * 0.8.dp.toPx()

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
                val gravity = fall * fall
                val giftX = spawnX + (progress - start) * travelWidth * 0.55f -
                    10f * scale * gravity
                val giftY = y + (23f + gravity * 54f + index * 3f) * scale
                rotate(
                    degrees = (if (index % 2 == 0) 1f else -1f) * fall * 48f,
                    pivot = Offset(giftX + 5f * scale, giftY + 4.5f * scale)
                ) {
                    drawGift(giftX, giftY, scale * 0.86f, giftColors[index])
                }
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
