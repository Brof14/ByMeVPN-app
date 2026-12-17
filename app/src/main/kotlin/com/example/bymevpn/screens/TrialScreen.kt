package com.example.bymevpn.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.example.bymevpn.components.ByMeSecondaryButton
import com.example.bymevpn.components.ByMeTopBar
import com.example.bymevpn.components.CheckmarkIcon
import com.example.bymevpn.components.ShieldLogo
import com.example.bymevpn.components.WinterGarlandFrame
import com.example.bymevpn.data.LocaleManager
import com.example.bymevpn.data.subscription.SubscriptionManager
import com.example.bymevpn.data.subscription.TrialActivationPolicy
import com.example.bymevpn.theme.AppColors
import com.example.bymevpn.theme.AppGradients

@Composable
fun TrialScreen(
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
    val checking by subManager.isSyncing.collectAsState()

    LaunchedEffect(Unit) { subManager.refreshStatus(forceBackend = true) }

    val offerTrial = TrialActivationPolicy.shouldOfferTrial(subscription)
    val trialAlreadyUsed = subscription?.trialUnavailableReason == "trial_already_used"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.BgCanvas)
    ) {
        ByMeTopBar(
            title = t("Пробный доступ", "Introductory offer"),
            onBackClick = onBackClick,
            onMoreClick = null
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ShieldLogo(size = 80.dp, isActive = true)

            Spacer(Modifier.height(12.dp))

            Text(
                text = when {
                    trialAlreadyUsed -> t("Пробный период использован", "Introductory offer used")
                    offerTrial -> t("7 дней за 10 ₽", "7 days for 10 RUB")
                    checking -> t("Проверяем предложение", "Checking offer")
                    else -> t("Пробный период недоступен", "Offer unavailable")
                },
                color = AppColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = when {
                    trialAlreadyUsed -> t(
                        "Предложение можно использовать один раз. Выберите основной тариф, чтобы продолжить пользоваться ByMeVPN.",
                        "The introductory offer is available once. Choose a regular plan to continue using ByMeVPN."
                    )
                    offerTrial -> t(
                        "Полный доступ на 7 дней. После пробного периода — 119 ₽ за 30 дней. ЮKassa может подключить автопродление на 119 ₽ за следующие 30 дней, если способ оплаты поддерживает сохранение. Stars и CryptoBot — разовая оплата без автопродления. Условия бот покажет перед подтверждением.",
                        "Full access for 7 days. After the introductory period, the plan is 119 RUB per 30 days. YooKassa may enable auto-renewal for 119 RUB per following 30 days when the payment method supports saving. Stars and CryptoBot are one-time payments without auto-renewal. The bot shows the applicable terms before confirmation."
                    )
                    checking -> t(
                        "Проверяем доступность предложения для вашего аккаунта.",
                        "Checking whether this offer is available for your account."
                    )
                    else -> t(
                        "Для продолжения выберите основной тариф или обновите статус аккаунта.",
                        "Choose a regular plan or refresh your account status to continue."
                    )
                },
                color = AppColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(18.dp))

            WinterGarlandFrame(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppGradients.AccentCard)
                        .border(1.dp, AppColors.BorderAccent, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (offerTrial) {
                        TrialFeatureRow(t("7 дней доступа за 10 ₽", "7 days of access for 10 RUB"))
                        TrialFeatureRow(t("До 2 устройств", "Up to 2 devices"))
                        TrialFeatureRow(t("Все доступные серверы и протоколы", "All available servers and protocols"))
                        TrialFeatureRow(t("Оплата и оформление в официальном Telegram-боте", "Checkout in the official Telegram bot"))
                    } else if (trialAlreadyUsed) {
                        TrialFeatureRow(t("Пробный доступ доступен один раз на аккаунт", "The introductory offer is available once per account"))
                        TrialFeatureRow(t("Выберите основной тариф, чтобы продолжить", "Choose a regular plan to continue"))
                    } else {
                        TrialFeatureRow(t("Проверка доступности выполняется сервером", "Offer eligibility is verified by the server"))
                        TrialFeatureRow(t("Основные тарифы доступны отдельно", "Regular plans are available separately"))
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            if (offerTrial) {
                ByMePrimaryButton(
                    text = t("Перейти в Telegram · 10 ₽", "Continue in Telegram · 10 RUB"),
                    enabled = !checking,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/ByMeVPNbot"))
                            )
                        }.onFailure {
                            Toast.makeText(
                                context,
                                t("Не удалось открыть Telegram. Попробуйте ещё раз.", "Could not open Telegram. Please try again."),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
                Spacer(Modifier.height(12.dp))
                ByMeSecondaryButton(
                    text = t("Посмотреть основные тарифы", "View regular plans"),
                    onClick = onChoosePlanClick
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = t("В боте нажмите «7 дней · 10 ₽» и выберите способ оплаты.", "In the bot, tap “7 days · 10 RUB” and choose a payment method."),
                    color = AppColors.TextMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            } else {
                ByMePrimaryButton(
                    text = t("Посмотреть тарифы", "View plans"),
                    onClick = onChoosePlanClick
                )
            }
        }
    }
}

@Composable
private fun TrialFeatureRow(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(AppColors.BgSurfaceAccent)
                .padding(5.dp),
            contentAlignment = Alignment.Center
        ) {
            CheckmarkIcon(color = AppColors.BrandMint, size = 14.dp)
        }
        Text(
            text = text,
            color = AppColors.TextPrimary,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
    }
}
