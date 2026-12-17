package com.example.bymevpn.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bymevpn.components.ByMePrimaryButton
import com.example.bymevpn.components.ByMeTopBar
import com.example.bymevpn.components.WinterGarlandFrame
import com.example.bymevpn.data.LocaleManager
import com.example.bymevpn.data.subscription.SubscriptionManager
import com.example.bymevpn.theme.AppColors
import com.example.bymevpn.theme.AppGradients

private data class WhitelistPackage(
    val gigabytes: Int,
    val priceRub: Int,
    val pricePerGb: String
)

private val whitelistPackages = listOf(
    WhitelistPackage(10, 39, "3,90"),
    WhitelistPackage(20, 69, "3,45"),
    WhitelistPackage(50, 139, "2,78"),
    WhitelistPackage(100, 249, "2,49")
)

@Composable
fun WhitelistScreen(
    onBackClick: () -> Unit,
    onChoosePlanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val language by LocaleManager.currentLanguage.collectAsState()
    val isRu = LocaleManager.isRussian(language = language)
    val t: (String, String) -> String = { ru, en -> if (isRu) ru else en }
    val subManager = remember { SubscriptionManager.getInstance(context) }
    val subscription by subManager.subscriptionStatus.collectAsState()
    val isChecking by subManager.isSyncing.collectAsState()

    LaunchedEffect(Unit) {
        subManager.refreshStatus(forceBackend = true)
    }

    val nowMs = remember(subscription) { System.currentTimeMillis() }
    val hasActivePlan = subscription?.let {
        it.isActive && !it.knownExpiryReached(nowMs)
    } == true

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.BgCanvas)
    ) {
        ByMeTopBar(
            title = t("Белые списки", "Allowlist traffic"),
            onBackClick = onBackClick,
            onMoreClick = null
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = t(
                    "Дополнительный трафик для сервисов из белых списков.",
                    "Additional traffic for services available through mobile network allowlists."
                ),
                color = AppColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )

            whitelistPackages.forEach { pack ->
                WinterGarlandFrame(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(6.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(AppGradients.AccentCard)
                            .border(1.dp, AppColors.BorderAccent, RoundedCornerShape(18.dp))
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "\${pack.gigabytes} \${if (isRu) "ГБ" else "GB"}",
                                color = AppColors.TextPrimary,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = t(
                                    "\${pack.pricePerGb} ₽ за 1 ГБ",
                                    "\${pack.priceRub.toDouble() / pack.gigabytes} RUB per GB"
                                ),
                                color = AppColors.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        Text(
                            text = if (isRu) "\${pack.priceRub} ₽" else "\${pack.priceRub} RUB",
                            color = AppColors.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            WinterGarlandFrame(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(AppColors.BgSurface)
                        .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = t("Как это работает", "How it works"),
                        color = AppColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = t(
                            "Пакет выдаётся отдельным профилем и работает отдельно от основной VPN-подписки. Для покупки нужна активная основная подписка. Оплата и выдача пакета выполняются в Telegram-боте.",
                            "Each package is issued as a separate profile and works independently from the main VPN subscription. An active main subscription is required. Payment and package delivery are handled by the Telegram bot."
                        ),
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            ByMePrimaryButton(
                text = when {
                    isChecking && !hasActivePlan -> t("Проверяем подписку…", "Checking subscription…")
                    hasActivePlan -> t("Открыть пакеты в Telegram", "Open packages in Telegram")
                    else -> t("Выбрать основную подписку", "Choose a main subscription")
                },
                enabled = !isChecking || hasActivePlan,
                onClick = {
                    if (hasActivePlan) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://t.me/ByMeVPNbot?start=web_traffic")
                                )
                            )
                        }.onFailure {
                            Toast.makeText(
                                context,
                                t("Не удалось открыть Telegram. Попробуйте ещё раз.", "Could not open Telegram. Please try again."),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    } else {
                        onChoosePlanClick()
                    }
                }
            )

            if (!hasActivePlan) {
                Text(
                    text = t(
                        "Покупка пакета доступна после оформления основной подписки ByMeVPN.",
                        "A package can be purchased after activating a regular ByMeVPN subscription."
                    ),
                    color = AppColors.TextMuted,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
