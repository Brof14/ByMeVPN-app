package com.example.bymevpn.components

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.delay

private data class SnowParticle(
    val xFraction: Float,
    val startOffset: Float,
    val radiusDp: Float,
    val driftDp: Float,
    val alpha: Float,
    val fallSpeedDpPerSecond: Float,
    val initialRotation: Float,
    val spinRadiansPerSecond: Float,
    val swayFrequency: Float,
    val isCrystal: Boolean
)

/*
 * A layered snowfall: small soft flakes carry most of the motion, while a few
 * slightly larger crystals catch the eye. Positions and speeds are deliberately
 * desynchronised so the field never moves like one looping sheet.
 */
private val SnowParticles = listOf(
    SnowParticle(0.03f, 0.08f, 1.65f, 7.0f, 0.38f, 25f, 0.2f, 0.31f, 0.34f, true),
    SnowParticle(0.08f, 0.73f, 1.05f, 5.0f, 0.31f, 31f, 1.4f, -0.22f, 0.27f, false),
    SnowParticle(0.13f, 0.38f, 1.35f, 8.0f, 0.34f, 22f, 2.6f, 0.38f, 0.42f, true),
    SnowParticle(0.18f, 0.92f, 0.95f, 6.0f, 0.28f, 34f, 3.3f, -0.27f, 0.29f, false),
    SnowParticle(0.23f, 0.19f, 1.85f, 9.0f, 0.43f, 20f, 4.1f, 0.42f, 0.31f, true),
    SnowParticle(0.28f, 0.61f, 1.10f, 5.5f, 0.32f, 29f, 5.2f, -0.19f, 0.38f, false),
    SnowParticle(0.33f, 0.04f, 1.45f, 7.0f, 0.36f, 26f, 0.8f, 0.29f, 0.25f, true),
    SnowParticle(0.38f, 0.49f, 0.90f, 5.0f, 0.29f, 32f, 2.1f, -0.35f, 0.33f, false),
    SnowParticle(0.43f, 0.84f, 1.75f, 8.5f, 0.41f, 21f, 3.7f, 0.33f, 0.40f, true),
    SnowParticle(0.48f, 0.28f, 1.00f, 6.0f, 0.30f, 30f, 5.9f, -0.24f, 0.28f, false),
    SnowParticle(0.53f, 0.67f, 1.55f, 7.5f, 0.38f, 24f, 1.8f, 0.36f, 0.37f, true),
    SnowParticle(0.58f, 0.13f, 0.95f, 5.0f, 0.27f, 33f, 3.1f, -0.31f, 0.30f, false),
    SnowParticle(0.63f, 0.43f, 1.90f, 9.5f, 0.44f, 19f, 4.4f, 0.40f, 0.43f, true),
    SnowParticle(0.68f, 0.89f, 1.05f, 6.0f, 0.31f, 28f, 0.6f, -0.21f, 0.32f, false),
    SnowParticle(0.73f, 0.24f, 1.50f, 8.0f, 0.37f, 23f, 2.9f, 0.34f, 0.39f, true),
    SnowParticle(0.78f, 0.57f, 1.00f, 5.5f, 0.29f, 32f, 5.1f, -0.29f, 0.26f, false),
    SnowParticle(0.83f, 0.02f, 1.80f, 9.0f, 0.42f, 20f, 1.2f, 0.39f, 0.35f, true),
    SnowParticle(0.88f, 0.76f, 0.95f, 5.0f, 0.28f, 34f, 3.5f, -0.25f, 0.41f, false),
    SnowParticle(0.93f, 0.35f, 1.55f, 7.5f, 0.38f, 24f, 5.7f, 0.32f, 0.30f, true),
    SnowParticle(0.98f, 0.95f, 1.05f, 6.0f, 0.30f, 29f, 2.3f, -0.23f, 0.36f, false),
    SnowParticle(0.10f, 0.54f, 1.35f, 8.0f, 0.35f, 27f, 4.8f, 0.37f, 0.28f, true),
    SnowParticle(0.31f, 0.31f, 1.00f, 5.5f, 0.29f, 33f, 0.9f, -0.28f, 0.38f, false),
    SnowParticle(0.69f, 0.71f, 1.70f, 8.5f, 0.40f, 22f, 3.9f, 0.35f, 0.33f, true),
    SnowParticle(0.90f, 0.16f, 0.95f, 5.0f, 0.28f, 31f, 1.7f, -0.20f, 0.42f, false)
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
        val travelHeight = size.height + 36.dp.toPx()
        val topOffset = 18.dp.toPx()
        val crystalStroke = 0.48.dp.toPx()

        for (flake in SnowParticles) {
            val distance = flake.startOffset * travelHeight +
                elapsedSeconds * flake.fallSpeedDpPerSecond * densityScale
            val y = distance % travelHeight - topOffset
            val slowDrift = sin(elapsedSeconds * flake.swayFrequency + flake.initialRotation)
            val flutter = sin(elapsedSeconds * (flake.swayFrequency * 2.15f) + flake.initialRotation * 1.7f)
            val sway = (slowDrift + flutter * 0.22f) * flake.driftDp * densityScale
            val x = flake.xFraction * size.width + sway
            val rotation = flake.initialRotation +
                elapsedSeconds * flake.spinRadiansPerSecond
            val radius = flake.radiusDp.dp.toPx()
            val color = Color(0xFFF2F7FC).copy(alpha = flake.alpha)

            if (flake.isCrystal) {
                drawNaturalSnowflake(
                    center = Offset(x, y),
                    radius = radius,
                    rotation = rotation,
                    color = color,
                    stroke = crystalStroke
                )
            } else {
                drawCircle(
                    color = color,
                    radius = radius * 0.72f,
                    center = Offset(x, y)
                )
            }
        }
    }
}

/** Six delicate arms with short side branches, kept small enough for the UI background. */
private fun DrawScope.drawNaturalSnowflake(
    center: Offset,
    radius: Float,
    rotation: Float,
    color: Color,
    stroke: Float
) {
    for (armIndex in 0 until 6) {
        val angle = rotation + armIndex * (PI.toFloat() / 3f)
        val ux = cos(angle)
        val uy = sin(angle)
        val tip = Offset(center.x + ux * radius * 1.42f, center.y + uy * radius * 1.42f)
        drawLine(
            color = color,
            start = center,
            end = tip,
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )

        val fork = Offset(center.x + ux * radius * 0.62f, center.y + uy * radius * 0.62f)
        val branchLength = radius * 0.42f
        for (sideIndex in 0..1) {
            val side = if (sideIndex == 0) -1f else 1f
            val branchAngle = angle + side * 0.82f
            drawLine(
                color = color.copy(alpha = color.alpha * 0.86f),
                start = fork,
                end = Offset(
                    fork.x + cos(branchAngle) * branchLength,
                    fork.y + sin(branchAngle) * branchLength
                ),
                strokeWidth = stroke * 0.82f,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * The wordmark gets only two small seasonal details: a thin snow shelf and a
 * compact Santa hat resting on the final letters. They stay out of the glyphs.
 */
@Composable
fun WinterBrandWordmark(
    fontSize: TextUnit = 26.sp,
    accentFontSize: TextUnit = fontSize,
    modifier: Modifier = Modifier
) {
    val brandLights = rememberInfiniteTransition(label = "wordmark-garland")
    val brandLightPhase by brandLights.animateFloat(
        initialValue = 0f,
        targetValue = 2f * PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_500, easing = LinearEasing)
        ),
        label = "wordmark-lights"
    )

    Row(
        modifier = modifier
            .drawWithContent {
                drawContent()

                val scale = (fontSize.value / 28f).coerceIn(0.9f, 1.25f)
                val left = 2.dp.toPx()
                val right = (size.width - 2.dp.toPx()).coerceAtLeast(left)
                val shelfY = size.height - 3.dp.toPx()
                val shelfDepth = 2.2.dp.toPx() * scale
                val shelf = Path().apply {
                    moveTo(left, shelfY + shelfDepth * 0.42f)
                    cubicTo(
                        size.width * 0.20f, shelfY - shelfDepth * 0.30f,
                        size.width * 0.31f, shelfY + shelfDepth * 0.45f,
                        size.width * 0.49f, shelfY - shelfDepth * 0.22f
                    )
                    cubicTo(
                        size.width * 0.67f, shelfY - shelfDepth * 0.75f,
                        size.width * 0.79f, shelfY + shelfDepth * 0.34f,
                        right, shelfY
                    )
                    lineTo(right, shelfY + shelfDepth)
                    lineTo(left, shelfY + shelfDepth)
                    close()
                }
                drawPath(
                    path = shelf,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFFF7FBFF), Color(0xFFBFD7E6)),
                        startY = shelfY - shelfDepth,
                        endY = shelfY + shelfDepth
                    )
                )
                val snowRim = Path().apply {
                    moveTo(left, shelfY + shelfDepth * 0.42f)
                    cubicTo(
                        size.width * 0.20f, shelfY - shelfDepth * 0.30f,
                        size.width * 0.31f, shelfY + shelfDepth * 0.45f,
                        size.width * 0.49f, shelfY - shelfDepth * 0.22f
                    )
                    cubicTo(
                        size.width * 0.67f, shelfY - shelfDepth * 0.75f,
                        size.width * 0.79f, shelfY + shelfDepth * 0.34f,
                        right, shelfY
                    )
                }
                drawPath(
                    path = snowRim,
                    color = Color.White.copy(alpha = 0.92f),
                    style = Stroke(width = 0.62.dp.toPx() * scale, cap = StrokeCap.Round)
                )

                // A fine warm wire with tiny glass bulbs tucked into the snow shelf.
                val wireY = shelfY + shelfDepth * 0.48f
                val wire = Path().apply {
                    moveTo(left + 1.dp.toPx(), wireY)
                    cubicTo(
                        size.width * 0.24f, wireY + shelfDepth * 0.28f,
                        size.width * 0.36f, wireY - shelfDepth * 0.12f,
                        size.width * 0.50f, wireY + shelfDepth * 0.18f
                    )
                    cubicTo(
                        size.width * 0.67f, wireY + shelfDepth * 0.38f,
                        size.width * 0.80f, wireY - shelfDepth * 0.16f,
                        right - 1.dp.toPx(), wireY
                    )
                }
                drawPath(
                    path = wire,
                    color = Color(0xFF6D5747).copy(alpha = 0.88f),
                    style = Stroke(width = 0.55.dp.toPx() * scale, cap = StrokeCap.Round)
                )
                val logoBulbColors = listOf(
                    Color(0xFFFFD18B), Color(0xFFD95661), Color(0xFF58B88A),
                    Color(0xFFFFD18B), Color(0xFFD95661), Color(0xFF58B88A), Color(0xFFFFD18B)
                )
                for (index in logoBulbColors.indices) {
                    val fraction = 0.10f + index * 0.133f
                    val pulse = (sin(brandLightPhase + index * 1.17f) + 1f) * 0.5f
                    val bulbCenter = Offset(
                        left + (right - left) * fraction,
                        wireY + sin(fraction * PI.toFloat() * 2f) * shelfDepth * 0.10f
                    )
                    drawCircle(
                        color = logoBulbColors[index].copy(alpha = 0.10f + pulse * 0.26f),
                        radius = 2.35.dp.toPx() * scale,
                        center = bulbCenter
                    )
                    drawRoundRect(
                        color = Color(0xFFD4C19D),
                        topLeft = Offset(
                            bulbCenter.x - 0.35.dp.toPx() * scale,
                            bulbCenter.y - 1.2.dp.toPx() * scale
                        ),
                        size = Size(0.7.dp.toPx() * scale, 0.75.dp.toPx() * scale),
                        cornerRadius = CornerRadius(0.3.dp.toPx() * scale)
                    )
                    drawCircle(
                        color = logoBulbColors[index].copy(alpha = 0.55f + pulse * 0.42f),
                        radius = 0.95.dp.toPx() * scale,
                        center = bulbCenter
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.38f + pulse * 0.42f),
                        radius = 0.30.dp.toPx() * scale,
                        center = Offset(
                            bulbCenter.x - 0.25.dp.toPx() * scale,
                            bulbCenter.y - 0.28.dp.toPx() * scale
                        )
                    )
                }

                // A compact red cap, fur brim and pom-pom, tilted over the last letter.
                val hatX = (size.width - 19.dp.toPx() * scale).coerceAtLeast(0f)
                val hatY = 1.2.dp.toPx()
                val hatW = 14.dp.toPx() * scale
                val hatH = 10.dp.toPx() * scale
                rotate(
                    degrees = -15f,
                    pivot = Offset(hatX + hatW * 0.54f, hatY + hatH * 0.72f)
                ) {
                    val hatPath = Path().apply {
                        moveTo(hatX + hatW * 0.08f, hatY + hatH * 0.75f)
                        cubicTo(
                            hatX + hatW * 0.30f, hatY + hatH * 0.40f,
                            hatX + hatW * 0.43f, hatY + hatH * 0.12f,
                            hatX + hatW * 0.72f, hatY + hatH * 0.04f
                        )
                        lineTo(hatX + hatW * 0.86f, hatY + hatH * 0.72f)
                        close()
                    }
                    drawPath(
                        path = hatPath,
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFE65A5D), Color(0xFF9F2C3B)),
                            start = Offset(hatX, hatY),
                            end = Offset(hatX + hatW, hatY + hatH)
                        )
                    )
                    drawPath(
                        path = hatPath,
                        color = Color(0xFFFFB0A8).copy(alpha = 0.72f),
                        style = Stroke(width = 0.55.dp.toPx() * scale)
                    )
                    drawRoundRect(
                        color = Color(0xFFF4F7F9),
                        topLeft = Offset(hatX, hatY + hatH * 0.68f),
                        size = Size(hatW * 0.92f, 2.5.dp.toPx() * scale),
                        cornerRadius = CornerRadius(1.3.dp.toPx() * scale)
                    )
                    drawCircle(
                        color = Color(0xFFF7FAFC),
                        radius = 2.0.dp.toPx() * scale,
                        center = Offset(hatX + hatW * 0.82f, hatY + hatH * 0.12f)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.74f),
                        radius = 0.65.dp.toPx() * scale,
                        center = Offset(hatX + hatW * 0.77f, hatY + hatH * 0.07f)
                    )
                }
            }
            .padding(top = 8.dp, bottom = 4.dp),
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

private data class GarlandBulb(
    val xFraction: Float,
    val yFraction: Float,
    val color: Color,
    val phaseOffset: Float
)

private val WinterGarlandBulbs = listOf(
    GarlandBulb(0.12f, 0.035f, Color(0xFFFFD18B), 0.0f),
    GarlandBulb(0.28f, 0.025f, Color(0xFFD95661), 1.7f),
    GarlandBulb(0.46f, 0.025f, Color(0xFF58B88A), 3.1f),
    GarlandBulb(0.64f, 0.025f, Color(0xFFFFD18B), 4.4f),
    GarlandBulb(0.82f, 0.035f, Color(0xFFD95661), 2.2f),
    GarlandBulb(0.965f, 0.22f, Color(0xFF58B88A), 5.1f),
    GarlandBulb(0.965f, 0.50f, Color(0xFFFFD18B), 1.1f),
    GarlandBulb(0.965f, 0.78f, Color(0xFFD95661), 3.8f),
    GarlandBulb(0.82f, 0.965f, Color(0xFF58B88A), 0.8f),
    GarlandBulb(0.64f, 0.975f, Color(0xFFFFD18B), 4.8f),
    GarlandBulb(0.46f, 0.975f, Color(0xFFD95661), 2.9f),
    GarlandBulb(0.28f, 0.975f, Color(0xFF58B88A), 5.7f),
    GarlandBulb(0.12f, 0.965f, Color(0xFFFFD18B), 2.5f),
    GarlandBulb(0.035f, 0.78f, Color(0xFFD95661), 4.2f),
    GarlandBulb(0.035f, 0.50f, Color(0xFF58B88A), 0.5f),
    GarlandBulb(0.035f, 0.22f, Color(0xFFFFD18B), 3.5f)
)

/**
 * The garland is drawn in a separate frame outside the server surface. Its
 * cable follows all four sides; small bulbs pulse out of phase and never cross
 * the server name, country, protocol or ping text.
 */
@Composable
fun WinterGarlandFrame(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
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

    val twinkle = remember { Animatable(0f) }
    LaunchedEffect(isForeground) {
        if (isForeground) {
            while (true) {
                twinkle.animateTo(
                    targetValue = 2f * PI.toFloat(),
                    animationSpec = tween(durationMillis = 3_900, easing = LinearEasing)
                )
                twinkle.snapTo(0f)
            }
        }
    }

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val inset = 2.2.dp.toPx()
            val frameWidth = (size.width - inset * 2f).coerceAtLeast(0f)
            val frameHeight = (size.height - inset * 2f).coerceAtLeast(0f)
            val topLeft = Offset(inset, inset)
            val frameSize = Size(frameWidth, frameHeight)
            val corner = CornerRadius(17.dp.toPx())
            val phase = twinkle.value

            // Dark insulated wire, with a second warm highlight that catches the eye.
            drawRoundRect(
                color = Color(0xFF806346).copy(alpha = 0.96f),
                topLeft = topLeft,
                size = frameSize,
                cornerRadius = corner,
                style = Stroke(width = 1.15.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFFE7D2A8).copy(alpha = 0.60f),
                topLeft = Offset(inset + 0.45.dp.toPx(), inset + 0.45.dp.toPx()),
                size = Size(
                    (frameWidth - 0.9.dp.toPx()).coerceAtLeast(0f),
                    (frameHeight - 0.9.dp.toPx()).coerceAtLeast(0f)
                ),
                cornerRadius = CornerRadius(16.5.dp.toPx()),
                style = Stroke(width = 0.34.dp.toPx())
            )

            for (bulb in WinterGarlandBulbs) {
                val center = Offset(
                    inset + frameWidth * bulb.xFraction,
                    inset + frameHeight * bulb.yFraction
                )
                val pulse = (sin(phase + bulb.phaseOffset) + 1f) * 0.5f
                val blink = (0.50f + pulse * 0.50f).coerceIn(0.45f, 1f)
                val bulbRadius = 2.05.dp.toPx()

                // Wide, softly feathered halo and a tighter saturated glow.
                drawCircle(
                    color = bulb.color.copy(alpha = 0.055f + pulse * 0.12f),
                    radius = 8.0.dp.toPx(),
                    center = center
                )
                drawCircle(
                    color = bulb.color.copy(alpha = 0.10f + pulse * 0.22f),
                    radius = 4.8.dp.toPx(),
                    center = center
                )

                // Small metal socket and the glass envelope.
                drawRoundRect(
                    color = Color(0xFFB99A6E).copy(alpha = 0.82f),
                    topLeft = Offset(center.x - 0.9.dp.toPx(), center.y - 3.0.dp.toPx()),
                    size = Size(1.8.dp.toPx(), 2.0.dp.toPx()),
                    cornerRadius = CornerRadius(0.55.dp.toPx())
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.72f * blink),
                            bulb.color.copy(alpha = 0.96f * blink),
                            bulb.color.copy(alpha = 0.78f * blink)
                        ),
                        center = Offset(center.x - 0.42.dp.toPx(), center.y - 0.52.dp.toPx()),
                        radius = 3.2.dp.toPx()
                    ),
                    radius = bulbRadius,
                    center = center
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.44f + pulse * 0.46f),
                    radius = 0.58.dp.toPx(),
                    center = Offset(center.x - 0.55.dp.toPx(), center.y - 0.62.dp.toPx())
                )
            }
        }
        content()
    }
}

/** Detailed vector sleigh flyby shared by the authentication header and the home screen. */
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

@Composable
fun WinterHomeFlyby(
    isRussian: Boolean,
    modifier: Modifier = Modifier
) {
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

    val captions = if (isRussian) {
        listOf(
            "Скорости в новом году!",
            "Пусть интернет летает",
            "Всегда оставайтесь на связи",
            "С Новым годом от ByMeVPN"
        )
    } else {
        listOf(
            "More speed in the new year!",
            "Let the internet fly",
            "Stay connected wherever you are",
            "Happy New Year from ByMeVPN"
        )
    }
    var captionIndex by remember(isRussian) { mutableStateOf(0) }
    LaunchedEffect(isForeground, isRussian) {
        if (isForeground) {
            while (true) {
                delay(4_200L)
                captionIndex = (captionIndex + 1) % captions.size
            }
        }
    }

    Box(modifier = modifier.height(68.dp)) {
        if (isForeground) {
            WinterSleighFlyby(modifier = Modifier.fillMaxSize())
        }
        Text(
            text = captions[captionIndex],
            color = Color(0xFFFFE7BB),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xD91B2934))
                .border(1.dp, Color(0x668D754F), RoundedCornerShape(20.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp)
        )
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
