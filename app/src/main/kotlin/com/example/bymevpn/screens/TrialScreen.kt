package com.example.bymevpn.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bymevpn.BuildConfig
import com.example.bymevpn.components.ByMePrimaryButton
import com.example.bymevpn.components.ByMeSecondaryButton
import com.example.bymevpn.components.ByMeTopBar
import com.example.bymevpn.data.LocaleManager
import com.example.bymevpn.data.api.ByMeApiClient
import com.example.bymevpn.data.api.ByMeApiClient
import com.example.bymevpn.data.subscription.SubscriptionManager
import com.example.bymevpn.data.subscription.TrialActivationPolicy
import com.example.bymevpn.theme.AppColors
import com.example.bymevpn.theme.AppGradients
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TrialScreen(
    onBackClick: () -> Unit,
    onChoosePlanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val language by LocaleManager.currentLanguage.collectAsState()
    val isRu = LocaleManager.isRussian(language = language)
    val t: (String, String) -> String = { ru, en -> if (isRu) ru else en }
    val subManager = remember { SubscriptionManager.getInstance(context) }
    val subscription by subManager.subscriptionStatus.collectAsState()
    val checking by subManager.isSyncing.collectAsState()
    val api = remember(context) { ByMeApiClient(context) }
    var checkoutEnabled by remember { mutableStateOf(false) }

    var selectedProvider by remember { mutableStateOf("yookassa") }
    var autoRenewConsent by remember { mutableStateOf(false) }
    var isPaying by remember { mutableStateOf(false) }
    var paymentStarted by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        subManager.refreshStatus(forceBackend = true)
        checkoutEnabled = runCatching { api.isPaidTrialCheckoutEnabled() }.getOrDefault(false)
    }

    val offerTrial = TrialActivationPolicy.shouldOfferTrial(subscription)
    val trialAlreadyUsed = subscription?.trialUnavailableReason == "trial_already_used"
    val active = subscription?.isUsable == true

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
            Text(
                text = when {
                    active -> t("Подписка активна", "Subscription active")
                    trialAlreadyUsed -> t("Пробный период использован", "Introductory offer used")
                    offerTrial -> t("7 дней за 10 ₽", "7 days for 10 RUB")
                    checking -> t("Проверяем предложение", "Checking offer")
                    else -> t("Пробный период недоступен", "Offer unavailable")
                },
                color = AppColors.TextPrimary,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = when {
                    active -> t(
                        "Доступ уже активен. Управляйте подпиской на главном экране.",
                        "Access is already active. Manage your subscription from the home screen."
                    )
                    trialAlreadyUsed -> t(
                        "Предложение можно использовать один раз. Выберите основной тариф, чтобы продолжить пользоваться ByMeVPN.",
                        "The introductory offer is available once. Choose a regular plan to continue using ByMeVPN."
                    )
                    offerTrial -> t(
                        "Полный доступ на 7 дней для 2 устройств. Оплата проходит через защищённую страницу выбранного провайдера — Telegram для покупки не нужен.",
                        "Full access for 7 days on 2 devices. Payment opens through the selected provider's secure checkout page; Telegram is not required."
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

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(AppGradients.AccentCard)
                    .border(1.dp, AppColors.BorderAccent, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TrialFeatureRow(t("7 дней доступа за 10 ₽", "7 days of access for 10 RUB"))
                TrialFeatureRow(t("До 2 устройств", "Up to 2 devices"))
                TrialFeatureRow(t("Все доступные серверы и протоколы", "All available servers and protocols"))
                TrialFeatureRow(
                    t(
                        "ЮKassa: автопродление 119 ₽ за 30 дней при явном согласии и поддержке сохранения способа оплаты.",
                        "YooKassa: renewal at 119 RUB per 30 days only with explicit consent and supported payment-method saving."
                    )
                )
                TrialFeatureRow(t("CryptoBot: разовая оплата без автопродления", "CryptoBot: one-time payment without auto-renewal"))
            }

            Spacer(Modifier.height(16.dp))

            if (offerTrial && !active && checkoutEnabled && BuildConfig.EXTERNAL_CHECKOUT_ENABLED) {
                Text(
                    text = t("Способ оплаты", "Payment method"),
                    color = AppColors.TextKicker,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("yookassa" to "ЮKassa", "crypto" to "CryptoBot").forEach { (provider, label) ->
                        val selected = selectedProvider == provider
                        Text(
                            text = label,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(13.dp))
                                .background(if (selected) AppColors.BgSurfaceElevated else AppColors.BgSurface)
                                .border(
                                    1.dp,
                                    if (selected) AppColors.SkyBlue else AppColors.BorderDefault,
                                    RoundedCornerShape(13.dp)
                                )
                                .clickable(enabled = !isPaying) {
                                    selectedProvider = provider
                                    autoRenewConsent = false
                                }
                                .padding(vertical = 13.dp),
                            color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                if (selectedProvider == "yookassa") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColors.BgSurface)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = autoRenewConsent,
                            onCheckedChange = { autoRenewConsent = it }
                        )
                        Text(
                            text = t(
                                "Согласен на автопродление: 119 ₽ за каждые следующие 30 дней. Отключить можно в настройках подписки.",
                                "I agree to auto-renewal at 119 RUB every following 30 days. It can be cancelled in subscription settings."
                            ),
                            color = AppColors.TextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                } else {
                    Text(
                        text = t("Разовая оплата без автопродления.", "One-time payment without auto-renewal."),
                        color = AppColors.TextMuted,
                        fontSize = 11.5.sp
                    )
                }
            }

            if (!error.isNullOrBlank()) {
                Text(error.orEmpty(), color = AppColors.StatusError, fontSize = 12.sp)
            }

            Spacer(Modifier.height(12.dp))

            when {
                active -> ByMePrimaryButton(
                    text = t("Посмотреть тарифы", "View plans"),
                    onClick = onChoosePlanClick
                )
                offerTrial && checkoutEnabled && BuildConfig.EXTERNAL_CHECKOUT_ENABLED -> {
                    ByMePrimaryButton(
                        text = if (isPaying) t("Создаём счёт…", "Preparing payment…")
                        else t("Оплатить 10 ₽", "Pay 10 RUB"),
                        enabled = !isPaying && !checking && (selectedProvider != "yookassa" || autoRenewConsent),
                        onClick = {
                            scope.launch {
                                isPaying = true
                                error = null
                                try {
                                    val checkout = withContext(Dispatchers.IO) {
                                        api.createPaidTrialPayment(selectedProvider, autoRenewConsent)
                                    }
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(checkout.paymentUrl))
                                    )
                                    paymentStarted = true
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (e: Exception) {
                                    error = e.message ?: t("Не удалось создать счёт.", "Could not create payment.")
                                } finally {
                                    isPaying = false
                                }
                            }
                        }
                    )
                    if (paymentStarted) {
                        Spacer(Modifier.height(8.dp))
                        ByMeSecondaryButton(
                            text = if (checking) t("Проверяем статус…", "Checking status…")
                            else t("Проверить статус оплаты", "Check payment status"),
                            onClick = {
                                scope.launch {
                                    subManager.refreshStatus(forceBackend = true)
                                    paymentStarted = false
                                }
                            }
                        )
                    }
                }
                offerTrial && (!checkoutEnabled || !BuildConfig.EXTERNAL_CHECKOUT_ENABLED) -> {
                    Text(
                        text = t(
                            "Покупка из приложения пока не включена на сервере. Telegram не используется как запасной способ оплаты.",
                            "In-app checkout is not enabled on the server yet. Telegram is not used as a fallback payment method."
                        ),
                        color = AppColors.TextMuted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    ByMePrimaryButton(
                        text = t("Посмотреть основные тарифы", "View regular plans"),
                        onClick = onChoosePlanClick
                    )
                }
                else -> ByMePrimaryButton(
                    text = t("Посмотреть тарифы", "View plans"),
                    onClick = onChoosePlanClick
                )
            }

            Spacer(Modifier.height(12.dp))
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
            Text("✓", color = AppColors.BrandMint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            text = text,
            color = AppColors.TextPrimary,
            fontSize = 12.5.sp,
            lineHeight = 17.sp
        )
    }
}
