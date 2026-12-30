package com.example.bymevpn.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bymevpn.components.ShieldLogo
import com.example.bymevpn.theme.AppColors

/**
 * Authentication identity block sized to the supplied ByMeVPN login reference.
 * The current mascot artwork includes its own seasonal details.
 */
@Composable
internal fun AuthBrandPanel(
    compact: Boolean,
    subtitle: String = "Вход или регистрация",
    modifier: Modifier = Modifier
) {
    val mascotSize = if (compact) 146.dp else 208.dp
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HolidayLightsGarland(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 48.dp else 76.dp)
        )

        Box(
            modifier = Modifier.size(mascotSize),
            contentAlignment = Alignment.Center
        ) {
            ShieldLogo(size = mascotSize)
        }

        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "ByMe",
                color = AppColors.TextPrimary,
                fontSize = if (compact) 34.sp else 38.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.6).sp
            )
            Text(
                text = "VPN",
                color = Color(0xFF17D47B),
                fontSize = if (compact) 34.sp else 38.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.3).sp
            )
        }

        Spacer(Modifier.height(3.dp))

        Text(
            text = subtitle,
            color = AppColors.TextSecondary,
            fontSize = if (compact) 16.sp else 18.sp,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun HolidayLightsGarland(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val wire = Path().apply {
            moveTo(0f, height * 0.27f)
            cubicTo(width * 0.15f, height * 0.32f, width * 0.20f, height * 0.84f, width * 0.34f, height * 0.47f)
            cubicTo(width * 0.43f, height * 0.22f, width * 0.48f, height * 0.18f, width * 0.50f, height * 0.28f)
            cubicTo(width * 0.55f, height * 0.48f, width * 0.65f, height * 0.77f, width * 0.76f, height * 0.43f)
            cubicTo(width * 0.87f, height * 0.14f, width * 0.92f, height * 0.19f, width, height * 0.32f)
        }
        drawPath(path = wire, color = Color(0xFF35414C), style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round))

        val colors = listOf(Color(0xFFFF4B52), Color(0xFF26D879), Color(0xFFFFB84A), Color(0xFF4AAEFF))
        val bulbCount = 12
        val bulbWidth = 6.5.dp.toPx()
        val bulbHeight = 11.dp.toPx()
        for (index in 0 until bulbCount) {
            val t = index / (bulbCount - 1f)
            val x = width * t
            val wireY = height * (0.28f + 0.18f * (1f - kotlin.math.abs(t - 0.5f) * 2f))
            val bulbY = wireY + 4.dp.toPx()
            val color = colors[index % colors.size]
            drawCircle(color.copy(alpha = 0.22f), 6.dp.toPx(), Offset(x, bulbY + bulbHeight * 0.45f))
            drawLine(Color(0xFF4B5660), Offset(x, wireY), Offset(x, bulbY), 1.dp.toPx(), cap = StrokeCap.Round)
            drawRoundRect(
                color = color,
                topLeft = Offset(x - bulbWidth / 2f, bulbY),
                size = Size(bulbWidth, bulbHeight),
                cornerRadius = CornerRadius(bulbWidth / 2f, bulbWidth / 2f)
            )
            drawCircle(Color.White.copy(alpha = 0.68f), 0.9.dp.toPx(), Offset(x - bulbWidth * 0.16f, bulbY + 2.dp.toPx()))
        }
    }
}
