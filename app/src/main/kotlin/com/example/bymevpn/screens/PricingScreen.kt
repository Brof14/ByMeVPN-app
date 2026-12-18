package com.example.bymevpn.screens

import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.width
import com.example.bymevpn.components.ByMeHaptics
import com.example.bymevpn.components.ByMePrimaryButton
import com.example.bymevpn.BuildConfig
import com.example.bymevpn.components.CheckmarkIcon
import com.example.bymevpn.components.ChevronLeftIcon
import com.example.bymevpn.components.CreditCardIcon
import com.example.bymevpn.components.LockIcon
import com.example.bymevpn.components.WinterGarlandFrame
import com.example.bymevpn.data.payment.YooKassaPaymentHandler
import com.example.bymevpn.data.payment.roundedMonthlyPrice
import com.example.bymevpn.data.api.ByMeApiClient
import com.example.bymevpn.data.api.ApiError
import com.example.bymevpn.data.api.PlanItem
import com.example.bymevpn.data.LocaleManager
import androidx.compose.runtime.collectAsState
import com.example.bymevpn.theme.AppColors
import com.example.bymevpn.theme.AppGradients
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PlanDuration(
    val title: String,
    val totalMonths: Int,
    val totalDays: Int
) {
    Month1("1 месяц", 1, 30),
    Month3("3 месяца", 3, 90),
    Month6("6 месяцев", 6, 180),
    Month12("12 месяцев", 12, 360)
}

private fun PlanDuration.apiCode(): String = when (this) {
    PlanDuration.Month1 -> "1m"
    PlanDuration.Month3 -> "3m"
    PlanDuration.Month6 -> "6m"
    PlanDuration.Month12 -> "12m"
}

/** Only a server-confirmed v2 plan with an exact device tier can be purchased. */
internal fun PlanDuration.matchesConfirmedPlan(plan: PlanItem, devices: Int): Boolean =
    plan.code == "${apiCode()}_d$devices" &&
        plan.devices == devices &&
        plan.days == totalDays &&
        plan.priceRub > 0

internal fun filterPlansByDeviceCount(plans: List<PlanItem>, devices: Int): List<PlanItem> =
    plans.filter { plan -> PlanDuration.values().any { it.matchesConfirmedPlan(plan, devices) } }

internal fun bestValuePlan(plans: List<PlanItem>, devices: Int): PlanDuration? {
    val confirmed = PlanDuration.values().mapNotNull { duration ->
        plans.firstOrNull { duration.matchesConfirmedPlan(it, devices) }
            ?.let { duration to it.priceRub }
    }
    if (confirmed.size != PlanDuration.values().size) return null
    return confirmed.minByOrNull { (duration, price) -> price.toDouble() / duration.totalDays }?.first
}

@Composable
fun PricingScreen(
    onBackClick: () -> Unit,
    initialDeviceCount: Int = 2,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val language by LocaleManager.currentLanguage.collectAsState()
    val isRu = LocaleManager.isRussian(language = language)
    val t: (String, String) -> String = { ru, en -> if (isRu) ru else en }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var selectedDeviceCount by remember(initialDeviceCount) {
        mutableIntStateOf(initialDeviceCount.takeIf { it in setOf(2, 5, 10) } ?: 2)
    }
    var selectedPlan by remember { mutableStateOf(PlanDuration.Month1) }
    var selectedProvider by remember { mutableStateOf("yookassa") }
    var serverPlans by remember { mutableStateOf<List<PlanItem>>(emptyList()) }
    var displayPlans by remember { mutableStateOf<List<PlanItem>>(emptyList()) }
    var plansLoading by remember { mutableStateOf(true) }
    var priceError by remember { mutableStateOf(false) }
    var mobileCatalogNotDeployed by remember { mutableStateOf(false) }
    var refreshSequence by remember { mutableIntStateOf(0) }
    var isPaying by remember { mutableStateOf(false) }

    LaunchedEffect(selectedDeviceCount, refreshSequence) {
        if (!BuildConfig.EXTERNAL_CHECKOUT_ENABLED) {
            serverPlans = emptyList()
            displayPlans = emptyList()
            plansLoading = false
            return@LaunchedEffect
        }
        val api = ByMeApiClient(context)
        serverPlans = emptyList()
        displayPlans = withContext(Dispatchers.IO) { api.getCachedPlans(selectedDeviceCount) }
        priceError = false
        mobileCatalogNotDeployed = false
        plansLoading = true
        try {
            serverPlans = api.getPlans(selectedDeviceCount)
            displayPlans = serverPlans
            priceError = serverPlans.none { it.devices == selectedDeviceCount && it.priceRub > 0 }
        } catch (e: CancellationException) {
            // Switching device tiers cancels the previous request; it must not
            // overwrite state belonging to the new selection.
            throw e
        } catch (e: Exception) {
            serverPlans = emptyList()
            priceError = true
            mobileCatalogNotDeployed = (e as? ApiError)?.httpStatusCode == 404
        }
        plansLoading = false
    }

    // Only a server-confirmed exact plan is eligible for actual checkout.
    val currentPlan = serverPlans.firstOrNull { selectedPlan.matchesConfirmedPlan(it, selectedDeviceCount) }
    val displayedPlan = displayPlans.firstOrNull { selectedPlan.matchesConfirmedPlan(it, selectedDeviceCount) }
    val currentPrice = displayedPlan?.priceRub ?: 0
    val currentPriceTitle = if (currentPlan == null && displayedPlan != null) {
        t("Последняя цена", "Last known price")
    } else {
        t("К оплате сейчас", "Amount due")
    }
    val currentPriceLabel = if (currentPrice > 0) "$currentPrice ₽" else t("Цена не подтверждена", "Price not confirmed")
    val bestValue = bestValuePlan(serverPlans, selectedDeviceCount)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.BgCanvas)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(bottom = 32.dp)
        ) {
            // Topbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(onClick = {
                            ByMeHaptics.tap(context)
                            onBackClick()
                        }),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColors.TopBarBackBg)
                            .border(1.dp, AppColors.TopBarBackBorder, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        ChevronLeftIcon(color = AppColors.TextSoft, size = 18.dp)
                    }
                }

                Text(
                    text = t("Выберите тариф", "Choose a plan"),
                    color = AppColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.8).sp
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (!BuildConfig.EXTERNAL_CHECKOUT_ENABLED) {
                Text(
                    text = t(
                        "Управление тарифами недоступно в этой версии приложения.",
                        "Plan selection is not available in this version of the app."
                    ),
                    color = AppColors.TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            } else {
            // Main Content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Text(
                    text = t("Устройства", "Devices"),
                    color = AppColors.TextKicker,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Device segment tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppColors.BgSurface)
                        .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(16.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DeviceCountTab(
                        label = t("2 устройства", "2 devices"),
                        selected = selectedDeviceCount == 2,
                        onClick = {
                            ByMeHaptics.selection(context)
                            selectedDeviceCount = 2
                        },
                        modifier = Modifier.weight(1f)
                    )
                    DeviceCountTab(
                        label = t("5 устройств", "5 devices"),
                        selected = selectedDeviceCount == 5,
                        onClick = {
                            ByMeHaptics.selection(context)
                            selectedDeviceCount = 5
                        },
                        modifier = Modifier.weight(1f)
                    )
                    DeviceCountTab(
                        label = t("10 устройств", "10 devices"),
                        selected = selectedDeviceCount == 10,
                        onClick = {
                            ByMeHaptics.selection(context)
                            selectedDeviceCount = 10
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (priceError && !plansLoading) {
                    Text(
                        text = if (displayPlans.isNotEmpty())
                            t("Показываем сохранённые цены. Для оплаты нужно обновить тарифы.", "Showing saved prices. Refresh plans before checkout.")
                        else if (mobileCatalogNotDeployed)
                            t("Покупка пока недоступна. Попробуйте позже.", "Purchases are temporarily unavailable. Please try again later.")
                        else
                            t("Не удалось загрузить тарифы. Попробуйте ещё раз.", "Could not load plans. Please try again."),
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = t("Повторить загрузку", "Retry loading"),
                        color = AppColors.BrandMint,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clickable { refreshSequence++ }
                            .padding(vertical = 12.dp)
                    )
                    } else if (plansLoading) {
                        Text(
                            text = if (displayPlans.isNotEmpty()) t("Обновляем цены…", "Updating prices…") else t("Загружаем тарифы…", "Loading plans…"),
                            color = AppColors.TextSecondary,
                            fontSize = 12.sp
                        )
                }
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = t("Срок подписки", "Subscription length"),
                    color = AppColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(8.dp))

                // 4 Plan options
                PlanDuration.values().forEach { plan ->
                    val verifiedPrice = displayPlans.firstOrNull {
                        plan.matchesConfirmedPlan(it, selectedDeviceCount)
                    }?.priceRub
                    val priceForPlan = verifiedPrice ?: 0

                    val monthlyRate = roundedMonthlyPrice(priceForPlan, plan.totalDays)

                    val isSelected = selectedPlan == plan
                    val isPopular = plan == bestValue

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        WinterGarlandFrame(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(6.dp)
                                    .heightIn(min = 68.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isSelected && isPopular) AppColors.BgSurfaceElevated
                                    else if (isSelected) AppColors.BgSurfaceAccent
                                    else AppColors.BgSurface
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) AppColors.BorderActiveGreen else AppColors.BorderDefault,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    ByMeHaptics.selection(context)
                                    selectedPlan = plan
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = if (isRu) plan.title else when (plan) { PlanDuration.Month1 -> "1 month"; PlanDuration.Month3 -> "3 months"; PlanDuration.Month6 -> "6 months"; PlanDuration.Month12 -> "12 months" },
                                    color = AppColors.TextPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = if (verifiedPrice == null) t("Тариф пока недоступен", "Plan unavailable") else if (plan == PlanDuration.Month1) t("$monthlyRate ₽ за месяц", "$monthlyRate RUB per month") else t("$monthlyRate ₽ в месяц при оплате за весь срок", "$monthlyRate RUB/month when paying for the full term"),
                                    color = AppColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = if (verifiedPrice != null) "$priceForPlan ₽" else "—",
                                    color = AppColors.TextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.5).sp
                                )

                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) AppColors.BrandMint else Color.Transparent)
                                        .border(
                                            1.dp,
                                            if (isSelected) AppColors.BrandMint else AppColors.TextMuted,
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        CheckmarkIcon(color = AppColors.BrandMintDarkText, size = 13.dp)
                                    }
                                }
                            }
                        }
                        }

                        if (isPopular) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-16).dp, y = (-8).dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AppGradients.PrimaryButton)
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = t("Лучшая цена", "Best value"),
                                    color = AppColors.BrandMintDarkText,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppColors.BgSurface)
                        .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CreditCardIcon(color = AppColors.SkyBlue, size = 16.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = t("Карта или СБП через ЮKassa", "Card or SBP via YooKassa"),
                        color = AppColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Transparent Price Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = currentPriceTitle,
                        color = AppColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Text(
                        text = currentPriceLabel,
                        color = AppColors.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                val monthUnitRu = when (selectedPlan.totalMonths) {
                    1 -> "месяц"
                    4 -> "месяца"
                    else -> "месяцев"
                }
                val monthUnitEn = if (selectedPlan.totalMonths == 1) "month" else "months"
                val deviceUnitRu = if (selectedDeviceCount == 2) "устройства" else "устройств"
                Text(
                    text = if (isRu) {
                        "Доступ на ${selectedPlan.totalMonths} $monthUnitRu · до $selectedDeviceCount $deviceUnitRu"
                    } else {
                        "Access for ${selectedPlan.totalMonths} $monthUnitEn · up to $selectedDeviceCount devices"
                    },
                    color = AppColors.TextMuted,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(top = 3.dp, bottom = 10.dp)
                )

                if (BuildConfig.EXTERNAL_CHECKOUT_ENABLED) {
                Text(
                    text = t(
                        "Разовый платёж · без автосписаний",
                        "One-time payment · no auto-renewal"
                    ),
                    color = AppColors.TextSecondary,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                Text(
                    text = t("Способ оплаты", "Payment method"),
                    color = AppColors.TextKicker,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                                .clickable(enabled = !isPaying) { selectedProvider = provider }
                                .padding(vertical = 13.dp),
                            color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }

                // CTA Button
                ByMePrimaryButton(
                    text = when {
                        isPaying -> t("Открываем оплату…", "Opening checkout…")
                        plansLoading -> t("Проверяем цену…", "Checking price…")
                        currentPlan?.purchaseEnabled == true -> t("Оплатить · $currentPrice ₽", "Pay · $currentPrice RUB")
                        currentPrice > 0 -> t("Оплата временно недоступна", "Checkout temporarily unavailable")
                        else -> t("Оплата пока недоступна", "Payment unavailable")
                    },
                    enabled = currentPlan?.purchaseEnabled == true && !plansLoading && !isPaying,
                    onClick = {
                        ByMeHaptics.tap(context)
                        val confirmed = currentPlan ?: return@ByMePrimaryButton
                        isPaying = true
                        scope.launch {
                            try {
                                val success = YooKassaPaymentHandler.startPayment(
                                    context = context,
                                    planCode = confirmed.code,
                                    planTitle = if (isRu) {
                                        "${selectedPlan.title} ($selectedDeviceCount $deviceUnitRu)"
                                    } else {
                                        "$selectedDeviceCount devices"
                                    },
                                    amountRub = confirmed.priceRub,
                                    days = confirmed.days,
                                    devices = selectedDeviceCount,
                                    provider = selectedProvider
                                )
                                if (!success) {
                                    Toast.makeText(context, t("Не удалось открыть оплату. Проверьте подключение и попробуйте снова.", "Could not open checkout. Check your connection."), Toast.LENGTH_LONG).show()
                                }
                            } finally {
                                isPaying = false
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LockIcon(color = AppColors.SkyBlue, size = 15.dp)
                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                    Text(
                        text = t("Безопасная оплата через ЮKassa", "Secure checkout via YooKassa"),
                        color = AppColors.TextSecondary,
                        fontSize = 11.sp
                    )
                }
                }
            }
            }
        }
    }
}

@Composable
private fun DeviceCountTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .then(if (selected) Modifier.background(AppGradients.PrimaryButton) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) AppColors.BrandMintDarkText else AppColors.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
