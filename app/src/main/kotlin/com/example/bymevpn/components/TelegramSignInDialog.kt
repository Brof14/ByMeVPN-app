package com.example.bymevpn.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.bymevpn.theme.AppColors
import com.example.bymevpn.theme.AppGradients

@Composable
fun TelegramSignInDialog(
    isRu: Boolean,
    statusText: String?,
    waitSeconds: Int,
    onOpenTelegramAgain: () -> Unit,
    onCancel: () -> Unit
) {
    Dialog(onDismissRequest = {}) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(AppColors.BgSurfaceElevated)
                .border(1.dp, AppColors.BorderAccent, RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(AppColors.BrandBlue, Color(0xFF0055CC)))),
                    contentAlignment = Alignment.Center
                ) {
                    PaperPlaneIcon(color = Color.White, size = 20.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = if (isRu) "Вход через Telegram" else "Telegram sign-in",
                        color = AppColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isRu) "Подтвердите вход в боте" else "Confirm in the bot",
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            Text(
                text = if (isRu) {
                    "Перейдите в Telegram и нажмите «Старт». Вернитесь сюда — вход завершится автоматически."
                } else {
                    "Open Telegram and tap Start. Return here — sign-in will complete automatically."
                },
                color = AppColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(AppColors.BgSurfaceAccent)
                    .border(1.dp, AppColors.BorderAccent, RoundedCornerShape(13.dp))
                    .padding(horizontal = 13.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                CircularProgressIndicator(
                    color = AppColors.SkyBlue,
                    modifier = Modifier.size(19.dp),
                    strokeWidth = 2.dp
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = statusText ?: if (isRu) "Ожидаем подтверждение…" else "Waiting for confirmation…",
                        color = AppColors.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isRu) "Осталось ${waitSeconds} с" else "${waitSeconds}s remaining",
                        color = AppColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(AppGradients.PrimaryButton)
                    .clickable(onClick = onOpenTelegramAgain),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isRu) "Открыть Telegram" else "Open Telegram",
                    color = AppColors.BrandMintDarkText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isRu) "Отмена" else "Cancel",
                    color = AppColors.TextMuted,
                    fontSize = 12.sp
                )
            }
        }
    }
}
