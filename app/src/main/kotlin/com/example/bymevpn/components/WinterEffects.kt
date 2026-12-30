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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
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
    SnowParticle(0.90f, 0.16f, 0.95f, 5.0f, 0.28f, 31f, 1.7f, -0.20f, 0.42f, false),
    SnowParticle(0.06f, 0.46f, 1.20f, 6.5f, 0.33f, 28f, 2.8f, 0.26f, 0.35f, true),
    SnowParticle(0.16f, 0.82f, 0.85f, 5.0f, 0.25f, 35f, 4.7f, -0.18f, 0.30f, false),
    SnowParticle(0.26f, 0.12f, 1.55f, 8.0f, 0.37f, 23f, 1.6f, 0.34f, 0.39f, true),
    SnowParticle(0.36f, 0.65f, 0.95f, 5.5f, 0.29f, 32f, 3.8f, -0.24f, 0.31f, false),
    SnowParticle(0.56f, 0.35f, 1.35f, 7.0f, 0.35f, 26f, 5.3f, 0.31f, 0.37f, true),
    SnowParticle(0.66f, 0.94f, 1.00f, 5.0f, 0.27f, 33f, 0.7f, -0.22f, 0.33f, false),
    SnowParticle(0.76f, 0.08f, 1.65f, 8.5f, 0.39f, 21f, 2.5f, 0.38f, 0.41f, true),
    SnowParticle(0.86f, 0.58f, 0.90f, 5.0f, 0.28f, 34f, 4.0f, -0.26f, 0.29f, false),
    SnowParticle(0.96f, 0.27f, 1.25f, 6.5f, 0.34f, 27f, 1.1f, 0.29f, 0.36f, true)
) + List(56) { index ->
    val seed = index + 35
    val depth = ((seed * 29 + 17) % 100) / 100f
    val spin = 0.08f + depth * 0.34f
    SnowParticle(
        xFraction = ((seed * 37 + 11) % 101) / 100f,
        startOffset = ((seed * 61 + 23) % 97) / 97f,
        radiusDp = 0.55f + depth * 1.65f,
        driftDp = 3.0f + depth * 13.0f,
        alpha = 0.15f + depth * 0.34f,
        fallSpeedDpPerSecond = 16f + depth * 38f,
        initialRotation = (seed % 31) * 0.202f,
        spinRadiansPerSecond = if (seed % 2 == 0) spin else -spin,
        swayFrequency = 0.20f + ((seed * 7) % 29) / 100f,
        isCrystal = seed % 5 == 0
    )
}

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
                if (radius >= 1.6.dp.toPx()) {
                    drawCircle(
                        color = color.copy(alpha = color.alpha * 0.10f),
                        radius = radius * 2.1f,
                        center = Offset(x, y)
                    )
                }
                drawNaturalSnowflake(
                    center = Offset(x, y),
                    radius = radius,
                    rotation = rotation,
                    color = color,
                    stroke = crystalStroke
                )
            } else {
                // A few larger, closer flakes get a very soft halo and varied size,
                // creating foreground depth without turning the whole screen white.
                if (radius >= 1.45.dp.toPx()) {
                    drawCircle(
                        color = color.copy(alpha = color.alpha * 0.14f),
                        radius = radius * 2.4f,
                        center = Offset(x, y)
                    )
                }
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
            color = Color(0xFF55E878),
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
            listOf("С наступающим!", "Скорость. Анонимность. Честность.", "ByMeVPN — всегда на связи")
        } else {
            listOf("Wishing you a bright New Year!", "Speed. Privacy. Honesty.", "ByMeVPN — stay connected")
        }
    }
    WinterFlybyScene(modifier = modifier, captions = captions)
}

private const val WINTER_FLYBY_INTERVAL_MS = 12_000L
private const val WINTER_FLYBY_DURATION_MS = 8_000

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
                // Start-to-start cadence is 12 seconds, including the 8-second crossing.
                // The coroutine is cancelled on pause/stop; no timer or drawing runs in background.
                delay(if (firstPass) WINTER_FLYBY_INTERVAL_MS else WINTER_FLYBY_INTERVAL_MS - WINTER_FLYBY_DURATION_MS)
                firstPass = false
                flight.snapTo(0f)
                visible = true
                flight.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = WINTER_FLYBY_DURATION_MS,
                        easing = LinearEasing
                    )
                )
                visible = false
                if (captions.isNotEmpty()) captionIndex = (captionIndex + 1) % captions.size
            }
        }
    }

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val density = LocalDensity.current
        val artworkWidth = (maxWidth * 0.70f).coerceAtMost(290.dp)
        val captionWidth = if (captions.isEmpty()) 0.dp else (maxWidth * 0.32f).coerceAtMost(132.dp)
        val connectorWidth = if (captions.isEmpty()) 0.dp else 12.dp
        val sceneWidth = artworkWidth + captionWidth + connectorWidth
        val sceneWidthPx = with(density) { sceneWidth.toPx() }
        val travelPx = with(density) { maxWidth.toPx() } + sceneWidthPx
        val xOffsetPx = -sceneWidthPx + flight.value * travelPx

        if (visible) {
            Row(
                modifier = Modifier
                    .offset(x = with(density) { xOffsetPx.toDp() })
                    .width(sceneWidth)
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (captions.isNotEmpty()) {
                    // This is a trailing banner, not a screen-fixed label. It shares
                    // the convoy's parent translation and is physically tethered to the sleigh.
                    Box(
                        modifier = Modifier
                            .width(captionWidth)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0xE51B2934))
                            .border(1.dp, Color(0x997D6A4D), RoundedCornerShape(11.dp))
                            .padding(horizontal = 9.dp, vertical = 7.dp),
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
                    Canvas(
                        modifier = Modifier
                            .width(connectorWidth)
                            .height(18.dp)
                    ) {
                        val centerY = size.height / 2f
                        drawLine(
                            color = Color(0xFFD8B77A),
                            start = Offset(0f, centerY),
                            end = Offset(size.width, centerY),
                            strokeWidth = 1.25.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawCircle(
                            color = Color(0xFFFFE7B2),
                            radius = 1.4.dp.toPx(),
                            center = Offset(size.width - 1.dp.toPx(), centerY)
                        )
                    }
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
    val fitScale = minOf(size.height / (86f * density), size.width / (250f * density)).coerceIn(0.72f, 1.12f)
    val scale = density * fitScale
    val gait = progress * PI.toFloat() * 14f
    val groundY = size.height * 0.66f + sin(progress * PI.toFloat() * 2f) * 0.8f * scale

    // The sleigh is behind the team. Taut traces run forward from Santa's hand
    // and attach to the lead harness; the animals face and travel to the right.
    val trace = Path().apply {
        moveTo(72f * scale, groundY - 10f * scale)
        cubicTo(104f * scale, groundY - 17f * scale, 125f * scale, groundY - 13f * scale, 151f * scale, groundY - 10f * scale)
        cubicTo(178f * scale, groundY - 13f * scale, 203f * scale, groundY - 13f * scale, 232f * scale, groundY - 11f * scale)
    }
    val lowerTrace = Path().apply {
        moveTo(72f * scale, groundY - 6f * scale)
        cubicTo(108f * scale, groundY - 5f * scale, 130f * scale, groundY - 2f * scale, 153f * scale, groundY - 3f * scale)
        cubicTo(180f * scale, groundY - 5f * scale, 205f * scale, groundY - 5f * scale, 232f * scale, groundY - 5f * scale)
    }
    drawPath(trace, Color(0xFFB88B54), style = Stroke(width = 1.45f * scale, cap = StrokeCap.Round))
    drawPath(lowerTrace, Color(0xFFE0C28F), style = Stroke(width = 1.05f * scale, cap = StrokeCap.Round))

    // Three distinct deer lead the convoy. The nearest animal is drawn last so
    // its harness and body sit naturally in front of the traces.
    val team = listOf(
        Triple(194f, 0.98f, 0.15f),
        Triple(151f, 0.94f, 0.72f),
        Triple(108f, 0.90f, 1.28f)
    )
    team.forEachIndexed { index, deer ->
        drawReindeer(
            x = deer.first * scale,
            y = groundY,
            scale = scale * deer.second,
            gait = gait + deer.third,
            isLeader = index == 0
        )
    }

    drawSleighAndSanta(
        x = 1.5f * scale,
        y = groundY,
        scale = scale,
        motion = progress * PI.toFloat() * 4f
    )

    // A restrained ground shadow and a few snow glints give the group depth.
    drawOval(
        Color(0xFF07111A).copy(alpha = 0.24f),
        topLeft = Offset(8f * scale, groundY + 19f * scale),
        size = Size(232f * scale, 5f * scale)
    )
    val sparklePhase = progress * PI.toFloat() * 2f
    listOf(24f to -25f, 96f to -31f, 174f to -28f, 238f to -20f).forEachIndexed { index, point ->
        val alpha = (0.20f + 0.18f * sin(sparklePhase + index * 1.7f)).coerceIn(0.06f, 0.42f)
        drawCircle(
            Color.White.copy(alpha = alpha),
            radius = 1.0f * scale,
            center = Offset(point.first * scale, groundY + point.second * scale)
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
    val bodyBounce = sin(gait * 2f) * 1.05f * scale
    val headNod = sin(gait + 0.8f) * 1.15f * scale
    val bodyY = y + bodyBounce
    val body = Brush.linearGradient(
        colors = listOf(Color(0xFFE9C18B), Color(0xFFC28A52), Color(0xFF89552F)),
        start = Offset(x + 4f * scale, bodyY - 14f * scale),
        end = Offset(x + 34f * scale, bodyY + 9f * scale)
    )

    // Tail and four independently phased legs remain behind the torso.
    val tailMotion = sin(gait * 1.25f) * 2.2f * scale
    val tail = Path().apply {
        moveTo(x + 4f * scale, bodyY - 5f * scale)
        cubicTo(
            x - 1f * scale, bodyY - 10f * scale + tailMotion,
            x - 6f * scale, bodyY - 7f * scale + tailMotion,
            x - 5f * scale, bodyY - 2f * scale
        )
    }
    drawPath(tail, Color(0xFF9A653D), style = Stroke(width = 2.3f * scale, cap = StrokeCap.Round))
    drawReindeerLeg(x + 10f * scale, bodyY + 5f * scale, gait + PI.toFloat(), scale, backLeg = true)
    drawReindeerLeg(x + 25f * scale, bodyY + 5f * scale, gait + 0.2f, scale, backLeg = true)
    drawReindeerLeg(x + 23f * scale, bodyY + 4f * scale, gait + 0.9f, scale, backLeg = false)
    drawReindeerLeg(x + 30f * scale, bodyY + 4f * scale, gait + PI.toFloat() + 0.9f, scale, backLeg = false)

    // Full torso, shoulder and warm underside form one readable animal silhouette.
    drawOval(
        body,
        topLeft = Offset(x + 2f * scale, bodyY - 11f * scale),
        size = Size(33f * scale, 19f * scale)
    )
    drawOval(
        Color(0xFFF0D7B3),
        topLeft = Offset(x + 10f * scale, bodyY - 2f * scale),
        size = Size(18f * scale, 8f * scale)
    )
    drawOval(
        Color(0xFF74472B).copy(alpha = 0.26f),
        topLeft = Offset(x + 5f * scale, bodyY - 9f * scale),
        size = Size(9f * scale, 5f * scale)
    )

    // Neck leans into the pull. Its angle and the head nod change subtly while running.
    val neck = Path().apply {
        moveTo(x + 23f * scale, bodyY - 7f * scale)
        cubicTo(
            x + 26f * scale, bodyY - 15f * scale,
            x + 28f * scale, bodyY - 22f * scale + headNod,
            x + 34f * scale, bodyY - 25f * scale + headNod
        )
        lineTo(x + 42f * scale, bodyY - 16f * scale + headNod)
        cubicTo(
            x + 38f * scale, bodyY - 8f * scale,
            x + 33f * scale, bodyY - 3f * scale,
            x + 28f * scale, bodyY - 1f * scale
        )
        close()
    }
    drawPath(
        neck,
        Brush.linearGradient(
            listOf(Color(0xFFE8BD88), Color(0xFFB77B48), Color(0xFF8A552F)),
            Offset(x + 25f * scale, bodyY - 23f * scale),
            Offset(x + 41f * scale, bodyY - 1f * scale)
        )
    )
    drawPath(
        Path().apply {
            moveTo(x + 31f * scale, bodyY - 12f * scale)
            quadraticTo(x + 35f * scale, bodyY - 8f * scale, x + 38f * scale, bodyY - 8f * scale)
        },
        Color(0xFFF2D7B1).copy(alpha = 0.82f),
        style = Stroke(width = 1.4f * scale, cap = StrokeCap.Round)
    )

    // Head, cheek and muzzle are intentionally larger than the legs: the face reads at phone size.
    val headY = bodyY - 25f * scale + headNod
    drawOval(
        Color(0xFFE7B982),
        topLeft = Offset(x + 31f * scale, headY - 6f * scale),
        size = Size(15f * scale, 12f * scale)
    )
    drawOval(
        Color(0xFFD49A61),
        topLeft = Offset(x + 40f * scale, headY - 2f * scale),
        size = Size(9f * scale, 7f * scale)
    )
    drawOval(
        Color(0xFFF3DAB8),
        topLeft = Offset(x + 43f * scale, headY + 1f * scale),
        size = Size(7f * scale, 4f * scale)
    )
    drawCircle(
        Color(0xFF34251F),
        radius = 0.95f * scale,
        center = Offset(x + 39f * scale, headY - 2.8f * scale)
    )
    drawCircle(
        if (isLeader) Color(0xFFD94A50) else Color(0xFF5B3928),
        radius = if (isLeader) 2.25f * scale else 1.45f * scale,
        center = Offset(x + 49f * scale, headY + 1.4f * scale)
    )
    if (isLeader) {
        drawCircle(
            Color(0xFFFFB7A2).copy(alpha = 0.7f),
            radius = 3.5f * scale,
            center = Offset(x + 49f * scale, headY + 1.4f * scale)
        )
        drawCircle(
            Color(0xFFD94A50),
            radius = 2.0f * scale,
            center = Offset(x + 49f * scale, headY + 1.4f * scale)
        )
    }

    // Ear and branching antlers have a solid silhouette rather than thin random spikes.
    val ear = Path().apply {
        moveTo(x + 34f * scale, headY - 4f * scale)
        quadraticTo(x + 29f * scale, headY - 12f * scale, x + 25f * scale, headY - 9f * scale)
        quadraticTo(x + 29f * scale, headY - 3f * scale, x + 34f * scale, headY - 2f * scale)
        close()
    }
    drawPath(ear, Color(0xFFC58B5B))
    val antlers = Path().apply {
        moveTo(x + 35f * scale, headY - 5f * scale)
        cubicTo(x + 34f * scale, headY - 12f * scale, x + 32f * scale, headY - 17f * scale, x + 29f * scale, headY - 20f * scale)
        moveTo(x + 33f * scale, headY - 14f * scale)
        lineTo(x + 27f * scale, headY - 15f * scale)
        moveTo(x + 32f * scale, headY - 17f * scale)
        lineTo(x + 36f * scale, headY - 20f * scale)
        moveTo(x + 42f * scale, headY - 5f * scale)
        cubicTo(x + 43f * scale, headY - 12f * scale, x + 46f * scale, headY - 16f * scale, x + 49f * scale, headY - 18f * scale)
        moveTo(x + 45f * scale, headY - 12f * scale)
        lineTo(x + 51f * scale, headY - 13f * scale)
    }
    drawPath(
        antlers,
        Color(0xFFEBD8B5),
        style = Stroke(width = 2.15f * scale, cap = StrokeCap.Round)
    )

    // Leather breast strap, collar and bell make the pulling harness unmistakable.
    drawLine(
        Color(0xFF713A31),
        Offset(x + 26f * scale, bodyY - 10f * scale),
        Offset(x + 35f * scale, bodyY - 8f * scale),
        strokeWidth = 3.4f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        Color(0xFFE5C48A),
        Offset(x + 34f * scale, bodyY - 8f * scale),
        Offset(x + 40f * scale, bodyY - 13f * scale),
        strokeWidth = 1.4f * scale,
        cap = StrokeCap.Round
    )
    drawCircle(
        Color(0xFFE7BD58),
        radius = 1.9f * scale,
        center = Offset(x + 31f * scale, bodyY - 6.5f * scale)
    )
    drawLine(
        Color(0xFFFFE6C1).copy(alpha = 0.48f),
        Offset(x + 8f * scale, bodyY - 7f * scale),
        Offset(x + 22f * scale, bodyY - 8f * scale),
        strokeWidth = 1.0f * scale,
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
    val lift = maxOf(0f, -swing)
    val kneeX = anchorX + swing * 3.7f * scale
    val kneeY = anchorY + (if (backLeg) 6.3f else 5.7f) * scale - lift * 1.2f * scale
    val hoofX = anchorX + swing * 7.2f * scale + (if (backLeg) -1.3f else 1.2f) * scale
    val hoofY = anchorY + (10.4f - lift * 3.0f) * scale
    val legColor = if (backLeg) Color(0xFF81502F) else Color(0xFF9B6038)

    drawLine(
        legColor,
        Offset(anchorX, anchorY),
        Offset(kneeX, kneeY),
        strokeWidth = 2.2f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        legColor,
        Offset(kneeX, kneeY),
        Offset(hoofX, hoofY),
        strokeWidth = 1.85f * scale,
        cap = StrokeCap.Round
    )
    drawRoundRect(
        Color(0xFF392B24),
        topLeft = Offset(hoofX - 1.25f * scale, hoofY - 0.1f * scale),
        size = Size(3.9f * scale, 1.8f * scale),
        cornerRadius = CornerRadius(0.7f * scale)
    )
    drawCircle(
        Color(0xFF6D452B),
        radius = 0.9f * scale,
        center = Offset(kneeX, kneeY)
    )
}

private fun DrawScope.drawSleighAndSanta(
    x: Float,
    y: Float,
    scale: Float,
    motion: Float
) {
    val bob = sin(motion) * 1.35f * scale
    val sway = sin(motion * 0.5f) * 0.55f * scale
    val sy = y + bob

    // Runner: a single continuous gold curve with a second highlight edge.
    val runner = Path().apply {
        moveTo(x + 5f * scale, sy + 17f * scale)
        cubicTo(x - 1f * scale, sy + 26f * scale, x + 8f * scale, sy + 30f * scale, x + 22f * scale, sy + 28f * scale)
        lineTo(x + 72f * scale, sy + 28f * scale)
        cubicTo(x + 84f * scale, sy + 28f * scale, x + 91f * scale, sy + 21f * scale, x + 84f * scale, sy + 15f * scale)
    }
    drawPath(runner, Color(0xFF9D713D), style = Stroke(width = 3.1f * scale, cap = StrokeCap.Round))
    drawPath(runner, Color(0xFFFFE5A4), style = Stroke(width = 1.0f * scale, cap = StrokeCap.Round))

    // Deep-red wooden hull, raised front tip and carved gold side rail.
    val hull = Path().apply {
        moveTo(x + 7f * scale, sy - 1f * scale)
        cubicTo(x + 23f * scale, sy + 1f * scale, x + 52f * scale, sy + 1f * scale, x + 75f * scale, sy + 3f * scale)
        cubicTo(x + 83f * scale, sy + 5f * scale, x + 87f * scale, sy + 1f * scale, x + 88f * scale, sy - 7f * scale)
        cubicTo(x + 95f * scale, sy - 2f * scale, x + 92f * scale, sy + 10f * scale, x + 82f * scale, sy + 16f * scale)
        lineTo(x + 25f * scale, sy + 17f * scale)
        cubicTo(x + 12f * scale, sy + 16f * scale, x + 7f * scale, sy + 9f * scale, x + 7f * scale, sy - 1f * scale)
        close()
    }
    drawPath(
        hull,
        Brush.linearGradient(
            listOf(Color(0xFFE85B5A), Color(0xFFB92E42), Color(0xFF6F2034)),
            Offset(x + 15f * scale, sy - 4f * scale),
            Offset(x + 76f * scale, sy + 19f * scale)
        )
    )
    drawPath(hull, Color(0xFFE9BD70), style = Stroke(width = 1.4f * scale))
    drawLine(
        Color(0xFFFFE0A0),
        Offset(x + 19f * scale, sy + 5f * scale),
        Offset(x + 75f * scale, sy + 6f * scale),
        strokeWidth = 1.1f * scale,
        cap = StrokeCap.Round
    )
    for (rivet in listOf(28f, 42f, 56f, 70f)) {
        drawCircle(Color(0xFFFFD98A), 0.8f * scale, Offset(x + rivet * scale, sy + 12f * scale))
    }

    // Curved backrest and the gift sack sit behind Santa, inside the sleigh.
    val backrest = Path().apply {
        moveTo(x + 20f * scale, sy + 2f * scale)
        cubicTo(x + 9f * scale, sy - 2f * scale, x + 10f * scale, sy - 17f * scale, x + 22f * scale, sy - 19f * scale)
        cubicTo(x + 30f * scale, sy - 20f * scale, x + 31f * scale, sy - 11f * scale, x + 26f * scale, sy - 7f * scale)
    }
    drawPath(backrest, Color(0xFF9C293C), style = Stroke(width = 5.0f * scale, cap = StrokeCap.Round))
    drawPath(backrest, Color(0xFFE8BD70), style = Stroke(width = 1.1f * scale, cap = StrokeCap.Round))
    val sackY = sy - 16f * scale + sway
    val sack = Path().apply {
        moveTo(x + 12f * scale, sackY + 5f * scale)
        cubicTo(x + 7f * scale, sackY - 5f * scale, x + 13f * scale, sackY - 20f * scale, x + 25f * scale, sackY - 19f * scale)
        cubicTo(x + 37f * scale, sackY - 18f * scale, x + 38f * scale, sackY - 5f * scale, x + 29f * scale, sackY + 3f * scale)
        close()
    }
    drawPath(sack, Color(0xFF76503A))
    drawPath(sack, Color(0xFFD4AA70), style = Stroke(width = 1.2f * scale))
    drawLine(
        Color(0xFFE7D0A7),
        Offset(x + 19f * scale, sackY - 16f * scale),
        Offset(x + 28f * scale, sackY - 16f * scale),
        strokeWidth = 2.0f * scale,
        cap = StrokeCap.Round
    )
    drawCircle(Color(0xFFE7BD70), 1.7f * scale, Offset(x + 28f * scale, sackY - 17f * scale))

    // Santa's coat and fur trim have a clear waist and shoulders.
    val coat = Path().apply {
        moveTo(x + 34f * scale, sy - 20f * scale)
        cubicTo(x + 26f * scale, sy - 18f * scale, x + 25f * scale, sy - 7f * scale, x + 29f * scale, sy + 5f * scale)
        lineTo(x + 59f * scale, sy + 6f * scale)
        cubicTo(x + 63f * scale, sy - 6f * scale, x + 58f * scale, sy - 20f * scale, x + 47f * scale, sy - 22f * scale)
        close()
    }
    drawPath(
        coat,
        Brush.linearGradient(
            listOf(Color(0xFFF05B59), Color(0xFFC72E42), Color(0xFF8D2638)),
            Offset(x + 29f * scale, sy - 20f * scale),
            Offset(x + 59f * scale, sy + 7f * scale)
        )
    )
    drawPath(coat, Color(0xFF792638), style = Stroke(width = 0.9f * scale))
    drawRoundRect(
        Color(0xFFF5EEE3),
        topLeft = Offset(x + 31f * scale, sy - 1f * scale),
        size = Size(27f * scale, 4.2f * scale),
        cornerRadius = CornerRadius(1.8f * scale)
    )
    drawRoundRect(
        Color(0xFFD7B66D),
        topLeft = Offset(x + 42f * scale, sy - 3f * scale),
        size = Size(7f * scale, 7f * scale),
        cornerRadius = CornerRadius(1.4f * scale)
    )
    drawCircle(Color(0xFFFFE6A4), 1.1f * scale, Offset(x + 45.5f * scale, sy + 0.5f * scale))

    // Face, moustache and layered beard.
    val faceCenter = Offset(x + 47f * scale, sy - 27f * scale + sway * 0.3f)
    drawCircle(Color(0xFFEEC9A8), 9.0f * scale, faceCenter)
    val beard = Path().apply {
        moveTo(x + 38f * scale, sy - 25f * scale)
        cubicTo(x + 35f * scale, sy - 17f * scale, x + 39f * scale, sy - 11f * scale, x + 47f * scale, sy - 10f * scale)
        cubicTo(x + 56f * scale, sy - 11f * scale, x + 60f * scale, sy - 18f * scale, x + 56f * scale, sy - 26f * scale)
        cubicTo(x + 52f * scale, sy - 20f * scale, x + 42f * scale, sy - 20f * scale, x + 38f * scale, sy - 25f * scale)
        close()
    }
    drawPath(beard, Color(0xFFF4F0E9))
    drawPath(
        Path().apply {
            moveTo(x + 39f * scale, sy - 24f * scale)
            quadraticTo(x + 47f * scale, sy - 19f * scale, x + 55f * scale, sy - 24f * scale)
        },
        Color(0xFFFFFCF7),
        style = Stroke(width = 2.7f * scale, cap = StrokeCap.Round)
    )
    drawCircle(Color(0xFF3B2C27), 0.9f * scale, Offset(x + 44f * scale, sy - 29f * scale))
    drawCircle(Color(0xFF3B2C27), 0.9f * scale, Offset(x + 50f * scale, sy - 29f * scale))
    drawCircle(Color(0xFFD58B7C), 1.35f * scale, Offset(x + 47f * scale, sy - 24f * scale))

    // Hat: recognisable red cap, broad fur brim and pom-pom.
    val hat = Path().apply {
        moveTo(x + 37f * scale, sy - 33f * scale)
        cubicTo(x + 39f * scale, sy - 43f * scale, x + 50f * scale, sy - 45f * scale, x + 56f * scale, sy - 34f * scale)
        lineTo(x + 54f * scale, sy - 31f * scale)
        close()
    }
    drawPath(hat, Color(0xFFC93645))
    drawPath(
        Path().apply {
            moveTo(x + 37f * scale, sy - 33f * scale)
            quadraticTo(x + 47f * scale, sy - 29f * scale, x + 56f * scale, sy - 34f * scale)
        },
        Color(0xFFFFF8EE),
        style = Stroke(width = 3.3f * scale, cap = StrokeCap.Round)
    )
    drawCircle(Color(0xFFFFF8EE), 3.0f * scale, Offset(x + 56f * scale, sy - 36f * scale))

    // Santa reaches forward and visibly holds the reins; the hand meets their origin.
    val armSwing = sin(motion + 0.7f) * 1.0f * scale
    drawLine(
        Color(0xFFB72C3F),
        Offset(x + 53f * scale, sy - 14f * scale),
        Offset(x + 70f * scale, sy - 10f * scale + armSwing),
        strokeWidth = 5.1f * scale,
        cap = StrokeCap.Round
    )
    drawCircle(Color(0xFFF4EEE5), 3.1f * scale, Offset(x + 72f * scale, sy - 10f * scale + armSwing))
    drawCircle(Color(0xFFD6B66C), 1.1f * scale, Offset(x + 72f * scale, sy - 10f * scale + armSwing))
}

private fun Context.findLifecycleOwner(): LifecycleOwner? {
    var current: Context? = this
    while (current != null) {
        if (current is LifecycleOwner) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}


object WinterCalendarPolicy {
    fun isNewYearDay(nowMillis: Long, timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()): Boolean {
        val c = java.util.Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        return c.get(java.util.Calendar.MONTH) == java.util.Calendar.JANUARY &&
            c.get(java.util.Calendar.DAY_OF_MONTH) == 1
    }
    fun isNewYearCelebrationWindow(nowMillis: Long, timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()): Boolean {
        val c = java.util.Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        return c.get(java.util.Calendar.MONTH) == java.util.Calendar.JANUARY &&
            c.get(java.util.Calendar.DAY_OF_MONTH) == 1 &&
            c.get(java.util.Calendar.HOUR_OF_DAY) in 0 until 6
    }
}

@Composable
fun WinterNewYearCelebration(
    isRussian: Boolean,
    year: Int,
    activeWindow: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "new-year-fireworks")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (activeWindow) 1_250 else 3_800,
                easing = LinearEasing
            )
        ),
        label = "firework-phase"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(15.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF163B32),
                        Color(0xFF172E3C),
                        Color(0xFF39243A),
                        Color(0xFF3B2A22)
                    )
                )
            )
            .border(1.dp, Color(0xD6E4BD73), RoundedCornerShape(15.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val bursts = listOf(
                Offset(size.width * 0.07f, size.height * 0.30f),
                Offset(size.width * 0.27f, size.height * 0.86f),
                Offset(size.width * 0.51f, size.height * 0.12f),
                Offset(size.width * 0.74f, size.height * 0.84f),
                Offset(size.width * 0.94f, size.height * 0.26f)
            )
            val colors = listOf(
                Color(0xFFFFD166),
                Color(0xFFFF6B75),
                Color(0xFF75E3AA),
                Color(0xFF9BD8FF),
                Color(0xFFFFC58B)
            )

            bursts.forEachIndexed { index, center ->
                val progress = (phase + index * 0.19f) % 1f
                val radius = size.minDimension *
                    (0.035f + progress * if (activeWindow) 0.44f else 0.25f)
                val intensity = if (activeWindow) 0.82f else 0.34f
                val color = colors[index].copy(alpha = (1f - progress) * intensity)

                drawCircle(
                    color = color.copy(alpha = color.alpha * 0.14f),
                    radius = radius * 1.35f,
                    center = center
                )
                repeat(if (activeWindow) 16 else 12) { ray ->
                    val angle = (2.0 * Math.PI * ray / (if (activeWindow) 16 else 12)).toFloat()
                    val inner = Offset(
                        center.x + kotlin.math.cos(angle) * radius * 0.30f,
                        center.y + kotlin.math.sin(angle) * radius * 0.30f
                    )
                    val outer = Offset(
                        center.x + kotlin.math.cos(angle) * radius,
                        center.y + kotlin.math.sin(angle) * radius
                    )
                    drawLine(
                        color,
                        inner,
                        outer,
                        strokeWidth = if (activeWindow) 1.55.dp.toPx() else 1.05.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color, if (activeWindow) 1.55.dp.toPx() else 1.1.dp.toPx(), outer)
                }
            }

            // Fine gold sparks travel independently from the larger bursts.
            repeat(if (activeWindow) 28 else 12) { index ->
                val drift = (phase + index * 0.071f) % 1f
                val xFraction = ((index * 37 + 11) % 97) / 97f
                val yFraction = (drift + (index % 4) * 0.13f) % 1f
                val x = xFraction * size.width
                val y = yFraction * size.height
                val alpha = (1f - drift) * if (activeWindow) 0.88f else 0.35f
                val radius = if (index % 3 == 0) 1.4.dp.toPx() else 0.8.dp.toPx()
                drawCircle(Color(0xFFFFE6A6).copy(alpha = alpha), radius, Offset(x, y))
            }
        }

        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (isRussian) "С Новым годом!" else "Happy New Year!",
                    color = Color(0xFFFFE7B0),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = if (activeWindow) {
                        if (isRussian) "Пусть этот год будет ярким." else "Let this year shine."
                    } else {
                        if (isRussian) "Спасибо, что вы с ByMeVPN." else "Thank you for being with ByMeVPN."
                    },
                    color = Color(0xFFE7F1F4),
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    maxLines = 2
                )
                Text(
                    text = year.toString(),
                    color = Color(0xFF8EF0A9),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp
                )
            }
            ShieldLogo(
                modifier = Modifier.padding(start = 12.dp),
                size = 82.dp
            )
        }
    }
}

/**
 * Decorative, non-interactive fireworks for the first six hours of local New Year's Day.
 * The drawing stays near the screen edges so navigation, controls and text remain unobstructed.
 */
@Composable
fun WinterNewYearAtmosphereOverlay() {
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            val now = java.util.Calendar.getInstance()
            nowMillis = now.timeInMillis

            val nextBoundary = (now.clone() as java.util.Calendar).apply {
                when {
                    get(java.util.Calendar.MONTH) == java.util.Calendar.DECEMBER &&
                        get(java.util.Calendar.DAY_OF_MONTH) == 31 -> {
                        add(java.util.Calendar.DAY_OF_MONTH, 1)
                        set(java.util.Calendar.HOUR_OF_DAY, 0)
                    }
                    get(java.util.Calendar.MONTH) == java.util.Calendar.JANUARY &&
                        get(java.util.Calendar.DAY_OF_MONTH) == 1 &&
                        get(java.util.Calendar.HOUR_OF_DAY) < 6 -> {
                        set(java.util.Calendar.HOUR_OF_DAY, 6)
                    }
                    else -> add(java.util.Calendar.HOUR_OF_DAY, 1)
                }
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }

            val untilBoundary = (nextBoundary.timeInMillis - now.timeInMillis).coerceAtLeast(1_000L)
            delay(untilBoundary.coerceAtMost(60L * 60L * 1_000L))
        }
    }

    if (!WinterCalendarPolicy.isNewYearCelebrationWindow(nowMillis)) return

    val transition = rememberInfiniteTransition(label = "new-year-atmosphere")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4_600, easing = LinearEasing)
        ),
        label = "atmosphere-phase"
    )

    Canvas(Modifier.fillMaxSize()) {
        val minDimension = size.minDimension
        val centers = listOf(
            Offset(size.width * 0.055f, size.height * 0.16f),
            Offset(size.width * 0.945f, size.height * 0.18f),
            Offset(size.width * 0.045f, size.height * 0.82f),
            Offset(size.width * 0.955f, size.height * 0.84f)
        )
        val palette = listOf(
            Color(0xFFFFD166),
            Color(0xFFFF7180),
            Color(0xFF78E0A7),
            Color(0xFF9BD8FF)
        )

        centers.forEachIndexed { index, center ->
            val progress = (phase + index * 0.25f) % 1f
            val radius = minDimension * (0.025f + progress * 0.145f)
            val color = palette[index].copy(alpha = (1f - progress) * 0.56f)

            drawCircle(
                color = color.copy(alpha = color.alpha * 0.14f),
                radius = radius * 1.45f,
                center = center
            )

            repeat(18) { ray ->
                val angle = (2.0 * Math.PI * ray / 18.0).toFloat()
                val inner = Offset(
                    center.x + kotlin.math.cos(angle) * radius * 0.28f,
                    center.y + kotlin.math.sin(angle) * radius * 0.28f
                )
                val outer = Offset(
                    center.x + kotlin.math.cos(angle) * radius,
                    center.y + kotlin.math.sin(angle) * radius
                )
                drawLine(
                    color,
                    inner,
                    outer,
                    strokeWidth = 1.1.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(color, 1.15.dp.toPx(), outer)
            }
        }

        // Sparse falling sparks stay close to the left and right edges.
        repeat(34) { index ->
            val drift = (phase + index * 0.037f) % 1f
            val side = if (index % 2 == 0) 0.035f else 0.965f
            val x = size.width * (side + kotlin.math.sin(phase * 2f + index) * 0.012f)
            val y = size.height * ((drift + (index % 5) * 0.17f) % 1f)
            val radius = if (index % 4 == 0) 1.7.dp.toPx() else 1.0.dp.toPx()
            val alpha = (0.18f + 0.48f * (1f - drift)).coerceIn(0f, 0.62f)
            drawCircle(Color(0xFFFFE6A6).copy(alpha = alpha), radius, Offset(x, y))
        }
    }
}

