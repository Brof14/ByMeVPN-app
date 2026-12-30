package com.example.bymevpn.screens

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.bymevpn.data.LocaleManager
import com.example.bymevpn.data.api.ByMeApiClient
import com.example.bymevpn.data.api.WhitelistPackageItem
import com.example.bymevpn.data.subscription.SubscriptionManager
import com.example.bymevpn.theme.AppColors
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WhitelistScreen(
    onBackClick: () -> Unit,
    onChoosePlanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = remember(context) { context.findLifecycleOwner() }
    val scope = rememberCoroutineScope()
    val language by LocaleManager.currentLanguage.collectAsState()
    val isRu = LocaleManager.isRussian(language = language)
    val t: (String, String) -> String = { ru, en -> if (isRu) ru else en }
    val subManager = remember { SubscriptionManager.getInstance(context) }
    val subscription by subManager.subscriptionStatus.collectAsState()
    val api = remember(context) { ByMeApiClient(context) }

    var packages by remember { mutableStateOf<List<WhitelistPackageItem>>(emptyList()) }
    var purchaseEnabled by remember { mutableStateOf(false) }
    var selectedPackage by rememberSaveable { mutableStateOf(20) }
    var isLoading by remember { mutableStateOf(true) }
    var isPaying by remember { mutableStateOf(false) }
    var isCheckingPayment by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var activeOrderId by rememberSaveable { mutableStateOf<String?>(null) }
    var activePaymentUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRequestId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var paymentStatus by rememberSaveable { mutableStateOf<String?>(null) }
    var deliveredProfileUrl by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val catalog = coroutineScope {
                val catalogRequest = async(Dispatchers.IO) { api.getWhitelistPackages() }
                val statusRequest = async(Dispatchers.IO) {
                    subManager.refreshStatus(forceBackend = true)
                }
                val loadedCatalog = catalogRequest.await()
                statusRequest.await()
                loadedCatalog
            }
            packages = catalog.packages
            purchaseEnabled = catalog.purchaseEnabled
            if (packages.none { it.packageGb == selectedPackage }) {
                selectedPackage = packages.firstOrNull()?.packageGb ?: 20
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            error = e.message ?: t("Не удалось загрузить пакеты.", "Could not load packages.")
        } finally {
            isLoading = false
        }
    }

    suspend fun checkActivePayment(showErrors: Boolean) {
        val orderId = activeOrderId ?: return
        if (isCheckingPayment) return
        isCheckingPayment = true
        if (showErrors) error = null
        try {
            val result = withContext(Dispatchers.IO) {
                api.checkWhitelistPayment(orderId)
            }
            paymentStatus = result.status
            deliveredProfileUrl = result.subscriptionUrl
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (showErrors) {
                error = e.message ?: t("Не удалось проверить оплату.", "Could not check payment.")
            }
        } finally {
            isCheckingPayment = false
        }
    }

    DisposableEffect(lifecycleOwner, activeOrderId) {
        val owner = lifecycleOwner
        if (owner == null || activeOrderId.isNullOrBlank()) {
            onDispose {}
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    scope.launch {
                        repeat(6) { attempt ->
                            checkActivePayment(showErrors = false)
                            if (paymentStatus != null && paymentStatus != "pending") return@launch
                            if (attempt < 5) delay(1_500L)
                        }
                    }
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose { owner.lifecycle.removeObserver(observer) }
        }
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
            Text(
                text = t("Оплата напрямую через ЮKassa.", "Direct payment through YooKassa."),
                color = AppColors.TextMuted,
                fontSize = 11.5.sp
            )

            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    color = AppColors.SkyBlue
                )
            } else {
                packages.forEach { pack ->
                    val selected = selectedPackage == pack.packageGb
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) AppColors.BgSurfaceElevated else AppColors.BgSurface)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) AppColors.SkyBlue else AppColors.BorderDefault,
                                shape = RoundedCornerShape(18.dp)
                            )
                            .clickable(enabled = !isPaying && activeOrderId == null) {
                                selectedPackage = pack.packageGb
                                pendingRequestId = UUID.randomUUID().toString()
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${pack.packageGb} ${if (isRu) "ГБ" else "GB"}",
                                color = AppColors.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isRu) {
                                    "${"%.2f".format(pack.priceRub.toDouble() / pack.packageGb).replace('.', ',')} ₽ за 1 ГБ"
                                } else {
                                    "${"%.2f".format(pack.priceRub.toDouble() / pack.packageGb)} RUB per GB"
                                },
                                color = AppColors.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        Text(
                            text = "${pack.priceRub} ₽",
                            color = AppColors.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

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

            if (!error.isNullOrBlank()) {
                Text(error.orEmpty(), color = AppColors.StatusError, fontSize = 12.sp)
            }

            if (!purchaseEnabled && !isLoading) {
                Text(
                    text = t(
                        "Покупка из приложения пока не включена на сервере.",
                        "In-app purchases have not been enabled on the server yet."
                    ),
                    color = AppColors.TextMuted,
                    fontSize = 12.sp
                )
            }

            ByMePrimaryButton(
                text = when {
                    isPaying -> t("Создаём счёт…", "Preparing payment…")
                    !hasActivePlan -> t("Выбрать основную подписку", "Choose a main subscription")
                    else -> t("Оплатить пакет", "Pay for package")
                },
                enabled = !isLoading && !isPaying && activeOrderId == null && (!hasActivePlan || (purchaseEnabled && packages.any { it.packageGb == selectedPackage })),
                onClick = {
                    if (!hasActivePlan) {
                        onChoosePlanClick()
                    } else {
                        scope.launch {
                            isPaying = true
                            error = null
                            try {
                                val invoice = withContext(Dispatchers.IO) {
                                    api.createWhitelistPayment(selectedPackage, "yookassa", pendingRequestId)
                                }
                                activeOrderId = invoice.orderId
                                activePaymentUrl = invoice.paymentUrl
                                paymentStatus = invoice.status
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(invoice.paymentUrl)))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                error = e.message ?: t("Не удалось создать счёт.", "Could not create payment.")
                            } finally {
                                isPaying = false
                            }
                        }
                    }
                }
            )

            if (activeOrderId != null) {
                if (!activePaymentUrl.isNullOrBlank() && paymentStatus != "fulfilled") {
                    Text(
                        text = t("Открыть страницу оплаты", "Open payment page"),
                        color = AppColors.SkyBlue,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activePaymentUrl)))
                            }
                            .padding(vertical = 8.dp),
                        textAlign = TextAlign.Center
                    )
                }
                ByMePrimaryButton(
                    text = if (isCheckingPayment) t("Проверяем оплату…", "Checking payment…")
                    else t("Проверить оплату", "Check payment"),
                    enabled = !isCheckingPayment,
                    onClick = {
                        scope.launch {
                            isCheckingPayment = true
                            error = null
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    api.checkWhitelistPayment(activeOrderId!!)
                                }
                                paymentStatus = result.status
                                deliveredProfileUrl = result.subscriptionUrl
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                error = e.message ?: t("Не удалось проверить оплату.", "Could not check payment.")
                            } finally {
                                isCheckingPayment = false
                            }
                        }
                    }
                )
                Text(
                    text = when (paymentStatus) {
                        "fulfilled" -> t("Пакет оплачен и активирован.", "Package paid and activated.")
                        "reconciliation_required" -> t("Платёж проверяется поддержкой. Не оплачивайте повторно.", "Payment is under review. Do not pay again.")
                        else -> t("После оплаты вернитесь сюда и проверьте статус.", "Return here after payment and check its status.")
                    },
                    color = if (paymentStatus == "fulfilled") AppColors.BrandMint else AppColors.TextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!deliveredProfileUrl.isNullOrBlank()) {
                    Text(
                        text = t("Профиль пакета готов. Открыть ссылку", "Package profile is ready. Open link"),
                        color = AppColors.SkyBlue,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(deliveredProfileUrl)))
                            }
                            .padding(vertical = 8.dp),
                        textAlign = TextAlign.Center
                    )
                }
                if (paymentStatus == "fulfilled") {
                    Text(
                        text = t("Купить ещё пакет", "Buy another package"),
                        color = AppColors.SkyBlue,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                activeOrderId = null
                                activePaymentUrl = null
                                paymentStatus = null
                                deliveredProfileUrl = null
                                pendingRequestId = UUID.randomUUID().toString()
                            }
                            .padding(vertical = 12.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}


private fun Context.findLifecycleOwner(): LifecycleOwner? {
    var current: Context? = this
    while (current != null) {
        if (current is LifecycleOwner) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}
