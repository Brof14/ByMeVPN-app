package com.example.bymevpn.components

import android.content.Context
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.bymevpn.BuildConfig
import com.example.bymevpn.data.LocaleManager
import com.example.bymevpn.theme.AppColors
import com.example.bymevpn.theme.AppGradients

@Composable
fun PrivacyPolicyDialog(
    isRussian: Boolean = LocaleManager.isRussian(),
    onDismiss: () -> Unit
) {
    LegalDocumentDialog(
        initialTab = 0,
        isRussian = isRussian,
        onDismiss = onDismiss
    )
}

@Composable
fun TermsOfServiceDialog(
    isRussian: Boolean = LocaleManager.isRussian(),
    onDismiss: () -> Unit
) {
    LegalDocumentDialog(
        initialTab = 1,
        isRussian = isRussian,
        onDismiss = onDismiss
    )
}

@Composable
fun LegalTermsDialog(onDismiss: () -> Unit) {
    val language by LocaleManager.currentLanguage.collectAsState()
    val isRu = remember(language) { LocaleManager.isRussian(language = language) }
    LegalDocumentDialog(
        initialTab = 0,
        isRussian = isRu,
        onDismiss = onDismiss
    )
}

@Composable
private fun LegalDocumentDialog(
    initialTab: Int,
    isRussian: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val showingPrivacy = selectedTab == 0

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(AppColors.BgSurface)
                .border(1.2.dp, AppColors.BorderDefault, RoundedCornerShape(24.dp))
                .padding(20.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (showingPrivacy) {
                            if (isRussian) "Политика конфиденциальности" else "Privacy Policy"
                        } else {
                            if (isRussian) "Условия использования" else "Terms of Service"
                        },
                        color = AppColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AppColors.TopBarIconBg)
                            .border(1.dp, AppColors.TopBarIconBorder, CircleShape)
                            .clickable(role = Role.Button, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        CloseXIcon(color = AppColors.TextSecondary, size = 16.dp)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppColors.BgInput)
                        .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(12.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LegalTabButton(
                        text = if (isRussian) "Конфиденциальность" else "Privacy",
                        selected = showingPrivacy,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    LegalTabButton(
                        text = if (isRussian) "Условия" else "Terms",
                        selected = !showingPrivacy,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(350.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (showingPrivacy) {
                        LegalSection(
                            title = if (isRussian) "1. Аккаунт и вход" else "1. Account and sign-in",
                            body = if (isRussian)
                                "В зависимости от способа входа обрабатываются Telegram ID, email, Google ID, имя профиля и данные сессии. Для входа по email отправляется одноразовый шестизначный код. На сервере хранится его защищённый хеш, срок действия и число попыток; сам код не сохраняется в открытом виде."
                            else
                                "Depending on the sign-in method, we process a Telegram ID, email address, Google account ID, profile name and session data. Email sign-in uses a one-time six-digit code. The server stores a protected code hash, expiry and attempt count, not the code in plain text."
                        )

                        LegalSection(
                            title = if (isRussian) "2. Подписка, устройства и платежи" else "2. Subscription, devices and payments",
                            body = if (isRussian)
                                "Для предоставления доступа обрабатываются тариф, срок подписки, лимит устройств, идентификаторы устройств и состояние подключения. При оплате могут обрабатываться сумма, валюта, номер заказа/платежа и его статус. Реквизиты банковской карты обрабатывает платёжный провайдер; приложение ByMeVPN не получает полный номер карты и CVC."
                            else
                                "To provide access, we process the plan, subscription term, device limit, device identifiers and connection state. A payment may involve the amount, currency, order/payment reference and status. Card details are handled by the payment provider; the ByMeVPN app does not receive the full card number or CVC."
                        )

                        LegalSection(
                            title = if (isRussian) "3. Технические и сетевые данные" else "3. Technical and network data",
                            body = if (isRussian)
                                "Для авторизации, защиты от злоупотреблений и диагностики могут обрабатываться IP-адрес запроса, время обращения, версия приложения, платформа, идентификатор установки, отпечаток устройства, выбранный сервер и диагностические события. VPN-трафик направляется через выбранный узел. Сетевые метаданные могут обрабатываться самим узлом и инфраструктурным провайдером согласно их настройкам и правилам. Мы не заявляем гарантию «нулевых логов» для всех серверов и сторонней инфраструктуры."
                            else
                                "For sign-in, abuse prevention and troubleshooting, we may process request IP address, request time, app version, platform, installation ID, device fingerprint, selected server and diagnostic events. VPN traffic is routed through the selected node. Network metadata may also be processed by that node and its infrastructure provider under their configuration and policies. We do not claim a universal zero-logs guarantee for every server and third-party system."
                        )

                        LegalSection(
                            title = if (isRussian) "4. Сторонние поставщики" else "4. Third-party providers",
                            body = if (isRussian)
                                "В зависимости от используемой функции данные могут передаваться Telegram (вход и бот), Google (вход), Brevo (доставка кодов на email), ЮKassa, Telegram Stars или CryptoBot (платежи), хостинг-провайдерам и выбранному DNS-провайдеру. Каждый поставщик обрабатывает данные по своим условиям и политике конфиденциальности."
                            else
                                "Depending on the feature used, data may be shared with Telegram (sign-in and bot), Google (sign-in), Brevo (email code delivery), YooKassa, Telegram Stars or CryptoBot (payments), hosting providers and the DNS resolver you select. Each provider processes data under its own terms and privacy policy."
                        )

                        LegalSection(
                            title = if (isRussian) "5. Хранение и удаление" else "5. Retention and deletion",
                            body = if (isRussian)
                                "Данные аккаунта и подписки хранятся, пока это необходимо для работы сервиса, безопасности, поддержки и исполнения обязательств. При удалении аккаунта доступ и профиль удаляются из рабочих систем. Платёжные подтверждения могут сохраняться отдельно для учёта, возвратов и разрешения споров; журналы инфраструктуры также могут иметь собственные сроки хранения. Удаление выполняется в разделе «Аккаунт» → «Удалить аккаунт»."
                            else
                                "Account and subscription data are kept while needed to operate the service, protect it, provide support and meet obligations. When an account is deleted, its profile and access are removed from operational systems. Payment evidence may be retained separately for accounting, refunds and disputes; infrastructure logs may have their own retention periods. Delete an account from Account → Delete account."
                        )

                        LegalSection(
                            title = if (isRussian) "6. Запросы и контакты" else "6. Requests and contact",
                            body = if (isRussian)
                                "По вопросам доступа, исправления или удаления данных напишите на support@bymevpn.com. При запросе укажите email аккаунта или Telegram ID, но не отправляйте одноразовые коды, пароли от почты или платёжные данные."
                            else
                                "For access, correction or deletion requests, contact support@bymevpn.com. Include the account email or Telegram ID, but never send one-time codes, your email password or payment credentials."
                        )
                    } else {
                        LegalSection(
                            title = if (isRussian) "1. Правила использования сервиса" else "1. Acceptable Use",
                            body = if (isRussian)
                                "ByMeVPN предназначен для защиты личной конфиденциальности и безопасности в открытых сетях. Запрещается использование сервиса для распространения вредоносного ПО, сетевых атак (DDoS) или иной незаконной деятельности."
                            else
                                "ByMeVPN is intended for personal privacy protection and network security. Use of the service for malware distribution, DDoS attacks, or unlawful activities is strictly prohibited."
                        )

                        LegalSection(
                            title = if (isRussian) "2. Подписки и лимиты устройств" else "2. Subscriptions & Limits",
                            body = if (isRussian)
                                "Активная подписка позволяет одновременно подключать 2, 5 или 10 личных устройств в зависимости от уровня доступа аккаунта. Неиспользуемые устройства можно отключить в разделе «Устройства»."
                            else
                                "An active subscription allows connecting 2, 5, or 10 personal devices simultaneously depending on your account tier. Unused devices can be removed in the Devices screen."
                        )

                        LegalSection(
                            title = if (isRussian) "3. Пробный доступ и поддержка" else "3. Trial Access & Support",
                            body = if (BuildConfig.EXTERNAL_CHECKOUT_ENABLED) {
                                if (isRussian)
                                    "Для новых аккаунтов: 7 дней за 10 ₽. Оплата проходит через ЮKassa. Автопродление по 119 ₽ за следующие 30 дней включается только при отдельном согласии и подтверждённой поддержке сохранения способа оплаты. Если автопродление не подключено, доступ нужно продлить вручную. По вопросам: support@bymevpn.com."
                                else
                                    "New accounts: 7 days for 10 RUB, paid through YooKassa. Auto-renewal at 119 RUB per following 30 days is enabled only with separate consent and confirmed payment-method saving. If auto-renewal is not enabled, renew manually. Support: support@bymevpn.com."
                            } else {
                                if (isRussian)
                                    "В этой версии приложения новые покупки пока недоступны. Вы можете войти в аккаунт и пользоваться подпиской, оформленной ранее. По вопросам: support@bymevpn.com."
                                else
                                    "New purchases are not available in this app version yet. You can sign in and use a subscription purchased earlier. Support: support@bymevpn.com."
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColors.BgInput)
                            .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(12.dp))
                            .clickable {
                                val targetUrl = if (showingPrivacy) "https://bymevpn.com/privacy" else "https://bymevpn.com/terms"
                                openBrowserUrl(context, targetUrl)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isRussian) "На сайте ↗" else "On web ↗",
                            color = AppColors.SkyBlue,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppGradients.PrimaryButton)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isRussian) "Понятно" else "Close",
                            color = AppColors.BrandMintDark,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegalTabButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) AppColors.BgSurfaceElevated else Color.Transparent)
            .then(
                if (selected) Modifier.border(1.dp, AppColors.BorderAccent, RoundedCornerShape(9.dp))
                else Modifier
            )
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) AppColors.BrandMintBright else AppColors.TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun LegalSection(title: String, body: String) {
    Column(modifier = Modifier.padding(bottom = 14.dp)) {
        Text(
            text = title,
            color = AppColors.SkyBlue,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = body,
            color = AppColors.TextSecondary,
            fontSize = 12.5.sp,
            lineHeight = 17.5.sp
        )
    }
}

private fun openBrowserUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {}
}
