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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.abs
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

/**
 * Restrained, hand-drawn winter convoy. The reindeer run in front of the sleigh
 * and the reins connect the sleigh to the harness, so the direction of pull reads
 * correctly at a glance.
 */
@Composable
fun WinterSleighFlyby(modifier: Modifier = Modifier) {
    WinterFlybyScene(modifier = modifier, captions = emptyList())
}

@Composable
fun WinterHomeFlyby(
    isRussian: Boolean,
    modifier: Modifier = Modifier
) {
    val captions = remember(isRussian) {
        if (isRussian) {
            listOf("С Новым годом от ByMeVPN", "Пусть всё работает быстро", "Оставайтесь на связи")
        } else {
            listOf("Happy New Year from ByMeVPN", "A faster start to the new year", "Stay connected")
        }
    }
    WinterFlybyScene(modifier = modifier, captions = captions)
}

@Composable
private fun WinterFlybyScene(
    modifier: Modifier,
    captions: List<String>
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

    val flight = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    var captionIndex by remember(captions) { mutableStateOf(0) }

    LaunchedEffect(isForeground, captions) {
        if (!isForeground) {
            visible = false
            flight.snapTo(0f)
        } else {
            var firstPass = true
            while (true) {
                // A single short crossing, then a quiet interval. The effect is
                // cancelled on pause, so no animation work runs in the background.
                delay(if (firstPass) 30_000L else 22_000L)
                firstPass = false
                flight.snapTo(0f)
                visible = true
                flight.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 8_000, easing = LinearEasing)
                )
                visible = false
                if (captions.isNotEmpty()) captionIndex = (captionIndex + 1) % captions.size
            }
        }
    }

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val density = LocalDensity.current
        val artworkWidth = (maxWidth * 0.62f).coerceAtMost(250.dp)
        val captionWidth = if (captions.isEmpty()) 0.dp else (maxWidth * 0.32f).coerceAtMost(132.dp)
        val captionGap = if (captions.isEmpty()) 0.dp else 6.dp
        val sceneWidth = artworkWidth + captionWidth + captionGap
        val sceneWidthPx = with(density) { sceneWidth.toPx() }
        val travelPx = with(density) { maxWidth.toPx() } + sceneWidthPx
        val xOffsetPx = -sceneWidthPx + flight.value * travelPx

        if (visible) {
            Row(
                modifier = Modifier
                    .offset(x = with(density) { xOffsetPx.toDp() })
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (captions.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .width(captionWidth)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color(0xE51B2934))
                            .border(1.dp, Color(0x997D6A4D), RoundedCornerShape(15.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = captions[captionIndex],
                            color = Color(0xFFFFE7BB),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.width(captionGap))
                }
                Canvas(
                    modifier = Modifier
                        .width(artworkWidth)
                        .fillMaxHeight()
                ) {
                    drawWinterConvoy(flight.value)
                }
            }
        }
    }
}

private fun DrawScope.drawWinterConvoy(progress: Float) {
    val fitScale = minOf(size.height / (84f * density), size.width / (250f * density)).coerceIn(0.58f, 1.12f)
    val scale = density * fitScale
    val groundY = size.height * 0.57f + sin(progress * PI.toFloat() * 2f) * 0.9f * scale

    // Two clear, continuous reins run from the sleigh to the nearest harness.
    val reinColor = Color(0xFFD8C39C)
    val reinUpper = Path().apply {
        moveTo(59f * scale, groundY - 8f * scale)
        cubicTo(104f * scale, groundY - 12f * scale, 128f * scale, groundY - 10f * scale, 150f * scale, groundY - 7f * scale)
        cubicTo(175f * scale, groundY - 11f * scale, 198f * scale, groundY - 10f * scale, 220f * scale, groundY - 8f * scale)
    }
    val reinLower = Path().apply {
        moveTo(59f * scale, groundY - 2f * scale)
        cubicTo(104f * scale, groundY - 2f * scale, 128f * scale, groundY + 2f * scale, 150f * scale, groundY + 1f * scale)
        cubicTo(176f * scale, groundY - 3f * scale, 198f * scale, groundY - 1f * scale, 220f * scale, groundY - 1f * scale)
    }
    drawPath(reinUpper, reinColor, style = Stroke(width = 1.3f * scale, cap = StrokeCap.Round))
    drawPath(reinLower, reinColor.copy(alpha = 0.9f), style = Stroke(width = 1.05f * scale, cap = StrokeCap.Round))

    // Three reindeer are ahead of the sleigh, all facing the direction of travel.
    val deerPositions = listOf(112f, 153f, 194f)
    deerPositions.forEachIndexed { index, deerX ->
        drawReindeer(
            x = deerX * scale,
            y = groundY,
            scale = scale,
            gait = progress * PI.toFloat() * 20f + index * 1.05f,
            isLeader = index == deerPositions.lastIndex
        )
    }

    drawSleighAndSanta(
        x = 2f * scale,
        y = groundY,
        scale = scale,
        motion = progress * PI.toFloat() * 4f
    )

    // Quiet snow glints give the crossing depth without a trail of floating props.
    val sparklePhase = progress * PI.toFloat() * 2f
    listOf(20f to -25f, 91f to -30f, 174f to -28f, 232f to -19f).forEachIndexed { i, point ->
        val alpha = (0.25f + 0.22f * sin(sparklePhase + i * 1.7f)).coerceIn(0.08f, 0.55f)
        val center = Offset(point.first * scale, groundY + point.second * scale)
        drawCircle(Color.White.copy(alpha = alpha), radius = 1.15f * scale, center = center)
    }
}

private fun DrawScope.drawReindeer(
    x: Float,
    y: Float,
    scale: Float,
    gait: Float,
    isLeader: Boolean
) {
    val bounce = sin(gait * 2f) * 1.4f * scale
    val bodyY = y + bounce
    val bodyCenter = Offset(x + 16f * scale, bodyY - 1f * scale)

    // Tail and hind legs sit behind the torso.
    val tail = Path().apply {
        moveTo(x + 2f * scale, bodyY - 4f * scale)
        quadraticTo(x - 5f * scale, bodyY - 8f * scale, x - 6f * scale, bodyY - 2f * scale)
        quadraticTo(x - 2f * scale, bodyY + 1f * scale, x + 3f * scale, bodyY - 1f * scale)
    }
    drawPath(tail, Color(0xFF8A5934), style = Stroke(width = 2.0f * scale, cap = StrokeCap.Round))

    drawReindeerLeg(x + 9f * scale, bodyY + 5f * scale, gait + PI.toFloat(), scale, backLeg = true)
    drawReindeerLeg(x + 24f * scale, bodyY + 5f * scale, gait, scale, backLeg = true)

    val bodyBrush = Brush.linearGradient(
        colors = listOf(Color(0xFFE7BD83), Color(0xFFB77A45), Color(0xFF85532F)),
        start = Offset(x + 4f * scale, bodyY - 10f * scale),
        end = Offset(x + 29f * scale, bodyY + 10f * scale)
    )
    drawOval(
        bodyBrush,
        topLeft = Offset(x + 2f * scale, bodyY - 10f * scale),
        size = Size(31f * scale, 17f * scale)
    )
    drawOval(
        Color(0xFFF0D5AE).copy(alpha = 0.9f),
        topLeft = Offset(x + 10f * scale, bodyY - 2f * scale),
        size = Size(17f * scale, 7f * scale)
    )
    drawOval(
        Color(0xFF85532F).copy(alpha = 0.38f),
        topLeft = Offset(x + 4f * scale, bodyY - 8.5f * scale),
        size = Size(8f * scale, 5f * scale)
    )

    // Neck, chest and head lean forward into the harness.
    val neck = Path().apply {
        moveTo(x + 22f * scale, bodyY - 6f * scale)
        cubicTo(x + 24f * scale, bodyY - 13f * scale, x + 27f * scale, bodyY - 20f * scale, x + 32f * scale, bodyY - 22f * scale)
        lineTo(x + 37f * scale, bodyY - 15f * scale)
        cubicTo(x + 34f * scale, bodyY - 8f * scale, x + 31f * scale, bodyY - 3f * scale, x + 28f * scale, bodyY - 1f * scale)
        close()
    }
    drawPath(
        neck,
        Brush.linearGradient(
            listOf(Color(0xFFE2B37A), Color(0xFFAC6F3C)),
            Offset(x + 23f * scale, bodyY - 19f * scale),
            Offset(x + 36f * scale, bodyY - 2f * scale)
        )
    )
    drawOval(
        Color(0xFFE9BD86),
        topLeft = Offset(x + 30f * scale, bodyY - 28f * scale),
        size = Size(13f * scale, 11f * scale)
    )
    drawOval(
        Color(0xFFD6A36B),
        topLeft = Offset(x + 38f * scale, bodyY - 23f * scale),
        size = Size(8f * scale, 6f * scale)
    )
    drawOval(
        Color(0xFFF3D5AD),
        topLeft = Offset(x + 40f * scale, bodyY - 20f * scale),
        size = Size(7f * scale, 4f * scale)
    )
    drawCircle(
        Color(0xFF34251E),
        radius = 1.05f * scale,
        center = Offset(x + 36.5f * scale, bodyY - 24f * scale)
    )
    drawCircle(
        if (isLeader) Color(0xFFD94E55) else Color(0xFF66402B),
        radius = if (isLeader) 2.3f * scale else 1.45f * scale,
        center = Offset(x + 46f * scale, bodyY - 19f * scale)
    )

    // Ears and branched antlers: a small number of confident strokes, not wire-like spikes.
    val ear = Path().apply {
        moveTo(x + 31f * scale, bodyY - 25f * scale)
        quadraticTo(x + 27f * scale, bodyY - 33f * scale, x + 24f * scale, bodyY - 31f * scale)
        quadraticTo(x + 27f * scale, bodyY - 25f * scale, x + 31f * scale, bodyY - 24f * scale)
    }
    drawPath(ear, Color(0xFFC58B5C))
    val antlers = Path().apply {
        moveTo(x + 34f * scale, bodyY - 27f * scale)
        cubicTo(x + 33f * scale, bodyY - 34f * scale, x + 31f * scale, bodyY - 37f * scale, x + 29f * scale, bodyY - 39f * scale)
        moveTo(x + 31f * scale, bodyY - 34f * scale)
        lineTo(x + 26f * scale, bodyY - 35f * scale)
        moveTo(x + 32f * scale, bodyY - 36f * scale)
        lineTo(x + 36f * scale, bodyY - 39f * scale)
        moveTo(x + 40f * scale, bodyY - 26f * scale)
        cubicTo(x + 41f * scale, bodyY - 32f * scale, x + 44f * scale, bodyY - 35f * scale, x + 46f * scale, bodyY - 36f * scale)
        moveTo(x + 43f * scale, bodyY - 33f * scale)
        lineTo(x + 48f * scale, bodyY - 34f * scale)
    }
    drawPath(
        antlers,
        Color(0xFFE5D1A5),
        style = Stroke(width = 2.05f * scale, cap = StrokeCap.Round)
    )

    // Collar and brass bell identify the harness; the lead animal has the red nose.
    drawLine(
        Color(0xFF8D303B),
        Offset(x + 27f * scale, bodyY - 11f * scale),
        Offset(x + 34f * scale, bodyY - 9f * scale),
        strokeWidth = 3.2f * scale,
        cap = StrokeCap.Round
    )
    drawCircle(
        Color(0xFFE7BD58),
        radius = 2.0f * scale,
        center = Offset(x + 31f * scale, bodyY - 7f * scale)
    )

    // Forelegs follow the same gallop with a slight phase offset from the rear pair.
    drawReindeerLeg(x + 22f * scale, bodyY + 5f * scale, gait + 0.65f, scale, backLeg = false)
    drawReindeerLeg(x + 29f * scale, bodyY + 4f * scale, gait + PI.toFloat() + 0.65f, scale, backLeg = false)

    // A soft highlight keeps the body readable on the dark home-screen background.
    drawLine(
        Color(0xFFFFE4BF).copy(alpha = 0.45f),
        Offset(bodyCenter.x - 7f * scale, bodyCenter.y - 5f * scale),
        Offset(bodyCenter.x + 5f * scale, bodyCenter.y - 6f * scale),
        strokeWidth = 1f * scale,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawReindeerLeg(
    anchorX: Float,
    anchorY: Float,
    phase: Float,
    scale: Float,
    backLeg: Boolean
) {
    val swing = sin(phase)
    val kneeX = anchorX + swing * (4.2f * scale)
    val kneeY = anchorY + (if (backLeg) 6.5f else 6f) * scale
    val hoofX = anchorX + swing * 8f * scale + (if (backLeg) -1.5f else 1.2f) * scale
    val hoofY = anchorY + (10.5f + kotlin.math.abs(swing) * 2f) * scale
    val legColor = if (backLeg) Color(0xFF82502F) else Color(0xFF9B6038)
    drawLine(
        legColor,
        Offset(anchorX, anchorY),
        Offset(kneeX, kneeY),
        strokeWidth = 2.15f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        legColor,
        Offset(kneeX, kneeY),
        Offset(hoofX, hoofY),
        strokeWidth = 1.9f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        Color(0xFF3B3028),
        Offset(hoofX - 1.1f * scale, hoofY + 0.6f * scale),
        Offset(hoofX + 2.3f * scale, hoofY + 0.6f * scale),
        strokeWidth = 2.1f * scale,
        cap = StrokeCap.Round
    )
    drawCircle(
        Color(0xFF6D452B),
        radius = 1.05f * scale,
        center = Offset(kneeX, kneeY)
    )
}

private fun DrawScope.drawSleighAndSanta(
    x: Float,
    y: Float,
    scale: Float,
    motion: Float
) {
    val bob = sin(motion) * 1.15f * scale
    val sy = y + bob

    // Curved runner and polished gold rail.
    val runner = Path().apply {
        moveTo(x + 5f * scale, sy + 17f * scale)
        cubicTo(x + 1f * scale, sy + 25f * scale, x + 9f * scale, sy + 29f * scale, x + 20f * scale, sy + 27f * scale)
        lineTo(x + 68f * scale, sy + 27f * scale)
        cubicTo(x + 82f * scale, sy + 27f * scale, x + 86f * scale, sy + 20f * scale, x + 80f * scale, sy + 16f * scale)
    }
    drawPath(runner, Color(0xFFDAB86C), style = Stroke(width = 2.8f * scale, cap = StrokeCap.Round))
    drawPath(
        runner,
        Color(0xFFFFE7A8).copy(alpha = 0.7f),
        style = Stroke(width = 0.8f * scale, cap = StrokeCap.Round)
    )

    // Sleigh body, raised bow and gold trim.
    val hull = Path().apply {
        moveTo(x + 8f * scale, sy - 1f * scale)
        cubicTo(x + 24f * scale, sy + 1f * scale, x + 54f * scale, sy + 2f * scale, x + 75f * scale, sy + 4f * scale)
        cubicTo(x + 82f * scale, sy + 7f * scale, x + 82f * scale, sy + 14f * scale, x + 73f * scale, sy + 18f * scale)
        lineTo(x + 23f * scale, sy + 16f * scale)
        cubicTo(x + 13f * scale, sy + 15f * scale, x + 8f * scale, sy + 10f * scale, x + 8f * scale, sy - 1f * scale)
        close()
    }
    drawPath(
        hull,
        Brush.linearGradient(
            listOf(Color(0xFFE25355), Color(0xFF9E2739), Color(0xFF681F31)),
            Offset(x + 15f * scale, sy - 3f * scale),
            Offset(x + 66f * scale, sy + 20f * scale)
        )
    )
    drawPath(hull, Color(0xFFE8B96C), style = Stroke(width = 1.35f * scale))
    drawLine(
        Color(0xFFFFD98A),
        Offset(x + 21f * scale, sy + 5f * scale),
        Offset(x + 70f * scale, sy + 7f * scale),
        strokeWidth = 1.05f * scale,
        cap = StrokeCap.Round
    )

    // Backrest and scroll at the rear of the sleigh.
    val backrest = Path().apply {
        moveTo(x + 15f * scale, sy + 1f * scale)
        cubicTo(x + 6f * scale, sy - 5f * scale, x + 8f * scale, sy - 15f * scale, x + 18f * scale, sy - 17f * scale)
        cubicTo(x + 25f * scale, sy - 18f * scale, x + 27f * scale, sy - 10f * scale, x + 23f * scale, sy - 7f * scale)
    }
    drawPath(backrest, Color(0xFFB83243), style = Stroke(width = 4.2f * scale, cap = StrokeCap.Round))
    drawPath(backrest, Color(0xFFE8B96C), style = Stroke(width = 1.05f * scale, cap = StrokeCap.Round))

    // Sack is tucked behind Santa rather than floating over the sleigh.
    val sack = Path().apply {
        moveTo(x + 54f * scale, sy - 8f * scale)
        cubicTo(x + 52f * scale, sy - 22f * scale, x + 60f * scale, sy - 29f * scale, x + 70f * scale, sy - 26f * scale)
        cubicTo(x + 80f * scale, sy - 23f * scale, x + 79f * scale, sy - 12f * scale, x + 69f * scale, sy - 8f * scale)
        close()
    }
    drawPath(sack, Color(0xFF8B5C3C))
    drawPath(sack, Color(0xFFD0A36A), style = Stroke(width = 1.1f * scale))
    drawLine(
        Color(0xFFE4C68F),
        Offset(x + 61f * scale, sy - 24f * scale),
        Offset(x + 70f * scale, sy - 25f * scale),
        strokeWidth = 2f * scale,
        cap = StrokeCap.Round
    )
    drawCircle(Color(0xFFD8B77A), 1.7f * scale, Offset(x + 69f * scale, sy - 26f * scale))

    // Santa's coat and shoulders.
    val coat = Path().apply {
        moveTo(x + 30f * scale, sy - 17f * scale)
        cubicTo(x + 23f * scale, sy - 17f * scale, x + 21f * scale, sy - 8f * scale, x + 24f * scale, sy + 3f * scale)
        lineTo(x + 53f * scale, sy + 5f * scale)
        cubicTo(x + 56f * scale, sy - 7f * scale, x + 51f * scale, sy - 18f * scale, x + 42f * scale, sy - 19f * scale)
        close()
    }
    drawPath(
        coat,
        Brush.linearGradient(
            listOf(Color(0xFFE24B50), Color(0xFFB9273A), Color(0xFF7E2034)),
            Offset(x + 28f * scale, sy - 18f * scale),
            Offset(x + 49f * scale, sy + 5f * scale)
        )
    )
    drawPath(coat, Color(0xFF7C2431), style = Stroke(width = 0.8f * scale))
    drawRoundRect(
        Color(0xFFF2E8D8),
        topLeft = Offset(x + 27f * scale, sy - 1f * scale),
        size = Size(24f * scale, 4f * scale),
        cornerRadius = CornerRadius(1.7f * scale)
    )
    drawRoundRect(
        Color(0xFFD7B66D),
        topLeft = Offset(x + 36f * scale, sy - 2f * scale),
        size = Size(7f * scale, 6f * scale),
        cornerRadius = CornerRadius(1.2f * scale)
    )
    drawCircle(Color(0xFFFFE09A), 1f * scale, Offset(x + 39.5f * scale, sy + 1f * scale))

    // Face, moustache and full beard.
    drawCircle(
        Color(0xFFF1C7A2),
        radius = 8.8f * scale,
        center = Offset(x + 40f * scale, sy - 22f * scale)
    )
    val beard = Path().apply {
        moveTo(x + 32f * scale, sy - 20f * scale)
        cubicTo(x + 30f * scale, sy - 13f * scale, x + 34f * scale, sy - 9f * scale, x + 40f * scale, sy - 8f * scale)
        cubicTo(x + 47f * scale, sy - 9f * scale, x + 50f * scale, sy - 14f * scale, x + 48f * scale, sy - 21f * scale)
        cubicTo(x + 45f * scale, sy - 17f * scale, x + 35f * scale, sy - 17f * scale, x + 32f * scale, sy - 20f * scale)
        close()
    }
    drawPath(beard, Color(0xFFF6F0E7))
    drawPath(
        Path().apply {
            moveTo(x + 34f * scale, sy - 21f * scale)
            quadraticTo(x + 40f * scale, sy - 17f * scale, x + 47f * scale, sy - 21f * scale)
        },
        Color(0xFFFFFBF4),
        style = Stroke(width = 2.7f * scale, cap = StrokeCap.Round)
    )
    drawCircle(Color(0xFF3B2C27), 0.95f * scale, Offset(x + 37f * scale, sy - 23f * scale))
    drawCircle(Color(0xFF3B2C27), 0.95f * scale, Offset(x + 43f * scale, sy - 23f * scale))
    drawCircle(Color(0xFFD98779), 1.5f * scale, Offset(x + 40f * scale, sy - 19f * scale))

    // Hat: red cap, fur brim and pom-pom.
    val hat = Path().apply {
        moveTo(x + 31f * scale, sy - 28f * scale)
        cubicTo(x + 34f * scale, sy - 39f * scale, x + 45f * scale, sy - 40f * scale, x + 49f * scale, sy - 29f * scale)
        lineTo(x + 47f * scale, sy - 27f * scale)
        close()
    }
    drawPath(hat, Color(0xFFC73542))
    drawPath(
        Path().apply {
            moveTo(x + 31f * scale, sy - 28f * scale)
            quadraticTo(x + 40f * scale, sy - 24f * scale, x + 49f * scale, sy - 29f * scale)
        },
        Color(0xFFFFF8EE),
        style = Stroke(width = 3.2f * scale, cap = StrokeCap.Round)
    )
    drawCircle(Color(0xFFFFF8EE), 3f * scale, Offset(x + 49f * scale, sy - 31f * scale))

    // Right arm holds the reins; the glove is clearly in front of the chest.
    drawLine(
        Color(0xFFB52D3C),
        Offset(x + 46f * scale, sy - 12f * scale),
        Offset(x + 58f * scale, sy - 8f * scale),
        strokeWidth = 5f * scale,
        cap = StrokeCap.Round
    )
    drawCircle(Color(0xFFF4EDE2), 3.0f * scale, Offset(x + 59f * scale, sy - 8f * scale))
    drawCircle(Color(0xFFD8B66A), 1.2f * scale, Offset(x + 59f * scale, sy - 8f * scale))
}



private fun Context.findLifecycleOwner(): LifecycleOwner? {
    var current: Context? = this
    while (current != null) {
        if (current is LifecycleOwner) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}
