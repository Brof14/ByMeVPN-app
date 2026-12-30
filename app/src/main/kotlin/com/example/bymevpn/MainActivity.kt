package com.example.bymevpn

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bymevpn.components.ShieldLogo
import com.example.bymevpn.components.WinterBrandWordmark
import com.example.bymevpn.components.WinterSnowfall
import com.example.bymevpn.components.WinterNewYearAtmosphereOverlay
import com.example.bymevpn.data.AccountRepository
import com.example.bymevpn.data.storage.SecureTokenStorage
import com.example.bymevpn.data.subscription.SubscriptionManager
import com.example.bymevpn.data.update.AppUpdateManager
import com.example.bymevpn.screens.AccountScreen
import com.example.bymevpn.screens.AdvancedSettingsScreen
import com.example.bymevpn.screens.DevicesScreen
import com.example.bymevpn.screens.HomeScreen
import com.example.bymevpn.screens.PricingScreen
import com.example.bymevpn.screens.RenewalScreen
import com.example.bymevpn.screens.SettingsScreen
import com.example.bymevpn.screens.SignInScreen
import com.example.bymevpn.screens.SignUpScreen
import com.example.bymevpn.screens.SplitTunnelingScreen
import com.example.bymevpn.screens.SupportScreen
import com.example.bymevpn.screens.TrialScreen
import com.example.bymevpn.screens.WhitelistScreen
import com.example.bymevpn.theme.AppColors
import com.example.bymevpn.theme.ByMeVPNTheme
import com.example.bymevpn.vpn.VpnManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

private object AppRoute {
    const val SignIn = "sign-in"
    const val SignUp = "sign-up"
    const val Home = "home"
    const val Settings = "settings"
    const val AdvancedSettings = "advanced-settings"
    const val SplitTunneling = "split-tunneling"
    const val Account = "account"
    const val Devices = "devices"
    const val Renewal = "renewal"
    const val Trial = "trial"
    const val Whitelist = "whitelist"
    const val Pricing = "pricing/{deviceCount}"
    const val Support = "support/{origin}"
}

class MainActivity : ComponentActivity() {
    private var lastAccountRefreshAt = 0L
    private var pendingExternalSubscription by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.AppTheme)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            AccountRepository.initAsync(applicationContext)
            handleIntent(intent)
        }
        setContent {
            ByMeVPNTheme {
                Box(Modifier.fillMaxSize()) {
                    val repoInitialized by AccountRepository.isInitialized.collectAsState()
                    if (!repoInitialized) {
                        StartupScreen()
                    } else {
                        Box(Modifier.fillMaxSize()) {
                            MainAppNav()
                            pendingExternalSubscription?.let { rawImport ->
                                ExternalSubscriptionImportDialog(
                                    sourceHost = externalImportHost(rawImport),
                                    onDismiss = { pendingExternalSubscription = null },
                                    onConfirm = {
                                        pendingExternalSubscription = null
                                        importExternalSubscription(rawImport)
                                    }
                                )
                            }
                        }
                    }
                    // One non-interactive overlay covers every navigation destination.
                    WinterSnowfall()
                    WinterNewYearAtmosphereOverlay()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (AccountRepository.isInitialized.value) {
            handleIntent(intent)
        } else {
            lifecycleScope.launch {
                AccountRepository.initAsync(applicationContext)
                handleIntent(intent)
            }
        }
    }

    private fun handleIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (BuildConfig.EXTERNAL_CHECKOUT_ENABLED &&
            data.scheme.equals("bymevpn", ignoreCase = true) &&
            data.host.equals("whitelist-payment", ignoreCase = true)
        ) {
            val orderId = data.getQueryParameter("order_id")
            if (orderId.isNullOrBlank()) {
                Toast.makeText(
                    applicationContext,
                    if (com.example.bymevpn.data.LocaleManager.isRussian()) {
                        "Не удалось определить заказ белого списка."
                    } else {
                        "Could not identify the allowlist order."
                    },
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            lifecycleScope.launch {
                val isRu = com.example.bymevpn.data.LocaleManager.isRussian()
                val message = runCatching {
                    com.example.bymevpn.data.api.ByMeApiClient(applicationContext)
                        .checkWhitelistPayment(orderId)
                }.fold(
                    onSuccess = { payment ->
                        when (payment.status) {
                            "fulfilled" -> if (isRu) {
                                "Пакет белого списка оплачен и активирован."
                            } else {
                                "Allowlist package paid and activated."
                            }
                            "reconciliation_required" -> if (isRu) {
                                "Платёж проверяется. Не оплачивайте повторно."
                            } else {
                                "Payment is under review. Do not pay again."
                            }
                            else -> if (isRu) {
                                "Оплата ещё подтверждается. Проверьте статус в разделе «Белые списки»."
                            } else {
                                "Payment is still processing. Check its status in Allowlist."
                            }
                        }
                    },
                    onFailure = {
                        if (isRu) "Не удалось проверить оплату. Откройте раздел «Белые списки» и повторите проверку."
                        else "Could not verify payment. Open Allowlist and check again."
                    }
                )
                Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            }
            return
        }

        if (BuildConfig.EXTERNAL_CHECKOUT_ENABLED && data.scheme == "bymevpn" && data.host == "payment") {
            val planCode = data.getQueryParameter("plan") ?: "1m"
            val days = data.getQueryParameter("days")?.toIntOrNull() ?: 30
            lifecycleScope.launch {
                val result = com.example.bymevpn.data.payment.YooKassaPaymentHandler.confirmPayment(applicationContext, planCode, days)
                val isRu = com.example.bymevpn.data.LocaleManager.isRussian()
                val message = if (result.isSuccess) {
                    if (isRu) "Оплата подтверждена, подписка активирована" else "Payment confirmed, subscription activated"
                } else {
                    if (isRu) "Оплата ещё не подтверждена сервером" else "Payment is not confirmed by the server yet"
                }
                Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            }
            return
        }

        if (data.scheme.equals("bymevpn", ignoreCase = true) && data.host.equals("sub", ignoreCase = true)) {
            val subUrl = data.getQueryParameter("url") ?: data.getQueryParameter("sub")
            if (!subUrl.isNullOrBlank()) pendingExternalSubscription = subUrl
        }
    }

    private fun importExternalSubscription(rawImport: String) {
        val storage = SecureTokenStorage.getInstance(applicationContext)
        if (!storage.getAccessToken().isNullOrBlank() || AccountRepository.currentUser.value != null) {
            Toast.makeText(
                applicationContext,
                if (com.example.bymevpn.data.LocaleManager.isRussian()) {
                    "Внешнюю подписку нельзя импортировать в аккаунт ByMeVPN. Выйдите из аккаунта, чтобы открыть её отдельно."
                } else {
                    "External subscriptions cannot replace your ByMeVPN account. Sign out to open one separately."
                },
                Toast.LENGTH_LONG
            ).show()
            return
        }

        lifecycleScope.launch {
            val result = SubscriptionManager.getInstance(applicationContext)
                .applySubscriptionUrl(rawImport, includeDeviceHeaders = false)
            if (result.isSuccess) {
                AccountRepository.createLocalProfile(applicationContext, "Imported subscription")
                storage.setExternalProfileMode(true)
                SubscriptionManager.getInstance(applicationContext)
                    .acceptExternalProfile(result.getOrThrow())
                VpnManager.getInstance(applicationContext).loadServers()
                Toast.makeText(
                    applicationContext,
                    if (com.example.bymevpn.data.LocaleManager.isRussian()) "Подписка импортирована" else "Subscription imported",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(
                    applicationContext,
                    if (com.example.bymevpn.data.LocaleManager.isRussian()) {
                        "Не удалось импортировать подписку. Проверьте ссылку и подключение к интернету."
                    } else {
                        "Could not import the subscription. Check the link and internet connection."
                    },
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun externalImportHost(rawImport: String): String = runCatching {
        val uri = Uri.parse(rawImport)
        uri.host?.takeIf { it.isNotBlank() } ?: ""
    }.getOrDefault("")


    override fun onResume() {
        super.onResume()
        // The manager can initialize its service observers and local state on IO;
        // never block the first resumed frame on singleton construction.
        lifecycleScope.launch(Dispatchers.IO) {
            VpnManager.getInstance(applicationContext).syncWithServiceState()
        }
        // An unreachable update host must not delay account and server refresh.
        lifecycleScope.launch(Dispatchers.IO) {
            AppUpdateManager.checkForUpdates(applicationContext)
        }
        if (BuildConfig.EXTERNAL_CHECKOUT_ENABLED) {
            lifecycleScope.launch(Dispatchers.IO) {
                com.example.bymevpn.data.payment.YooKassaPaymentHandler.checkAndCompletePendingPayment(applicationContext)
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val appContext = applicationContext

            val now = SystemClock.elapsedRealtime()
            val hasSession = !SecureTokenStorage.getInstance(appContext).getAccessToken().isNullOrBlank()
            if (hasSession && (lastAccountRefreshAt == 0L || now - lastAccountRefreshAt >= 20_000L)
            ) {
                lastAccountRefreshAt = now
                coroutineScope {
                    val profile = async { AccountRepository.refreshProfile(appContext) }
                    val devices = async { AccountRepository.refreshDevices(appContext) }
                    val status = SubscriptionManager.getInstance(appContext)
                        .refreshStatus(forceBackend = true).getOrNull()
                    // /servers is entitlement-gated. Fetch it only after the
                    // current account's authoritative status confirms access.
                    if (status?.isUsable == true) VpnManager.getInstance(appContext).loadServers()
                    profile.await()
                    devices.await()
                }
            }
        }
    }
}

@Composable
private fun StartupScreen() {
    val isRussian = com.example.bymevpn.data.LocaleManager.isRussian()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.BgCanvas),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Column(
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(144.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color(0x263AC7A8),
                                Color(0x1249BFCC),
                                Color.Transparent
                            )
                        )
                    ),
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) {
                ShieldLogo(
                    modifier = Modifier.size(100.dp),
                    size = 100.dp,
                    isActive = true
                )
            }
            Spacer(Modifier.height(8.dp))
            WinterBrandWordmark(
                fontSize = 25.sp,
                accentFontSize = 25.sp
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = if (isRussian) "Скорость. Анонимность. Честность." else "Speed. Privacy. Honesty.",
                color = AppColors.TextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(26.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = AppColors.BrandMint,
                strokeWidth = 2.dp
            )
        }
    }
}

@Composable
private fun ExternalSubscriptionImportDialog(
    sourceHost: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val isRu = com.example.bymevpn.data.LocaleManager.isRussian()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.BgSurfaceElevated,
        titleContentColor = AppColors.TextPrimary,
        textContentColor = AppColors.TextSecondary,
        title = {
            Text(if (isRu) "Импортировать конфигурацию?" else "Import this configuration?")
        },
        text = {
            Text(
                if (isRu) {
                    val source = sourceHost.ifBlank { "внешняя ссылка" }
                    "Источник: $source. Это сторонняя конфигурация: её оператор может видеть метаданные вашего трафика. Импорт заменит список серверов отдельного профиля. Продолжайте, только если доверяете источнику."
                } else {
                    val source = sourceHost.ifBlank { "external link" }
                    "Source: $source. This is a third-party configuration; its operator may see your traffic metadata. Importing replaces the server list in a separate profile. Continue only if you trust the source."
                }
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(if (isRu) "Импортировать" else "Import", color = AppColors.BrandMint)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isRu) "Отмена" else "Cancel", color = AppColors.TextSecondary)
            }
        }
    )
}

@Composable
fun MainAppNav() {
    val context = LocalContext.current
    val currentUser by AccountRepository.currentUser.collectAsState()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    LaunchedEffect(Unit) {
        com.example.bymevpn.data.settings.SettingsRepository.getInstance(context).settingsFlow.collect { settings ->
            com.example.bymevpn.data.LocaleManager.setLanguage(com.example.bymevpn.data.AppLanguage.fromCode(settings.language))
        }
    }

    fun navigate(route: String) {
        navController.navigate(route) { launchSingleTop = true }
    }

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(AppRoute.Home) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateHomeAfterAuth() {
        navController.navigate(AppRoute.Home) {
            popUpTo(AppRoute.SignIn) { inclusive = true }
            launchSingleTop = true
        }
    }

    fun logout() {
        VpnManager.stopVpn(context)
        AccountRepository.logout(context)
        navController.navigate(AppRoute.SignIn) {
            popUpTo(AppRoute.Home) { inclusive = true }
            launchSingleTop = true
        }
    }

    LaunchedEffect(currentUser, currentRoute) {
        when {
            currentUser != null && (currentRoute == AppRoute.SignIn || currentRoute == AppRoute.SignUp) ->
                navigateHomeAfterAuth()
            currentUser == null && currentRoute != null && currentRoute !in setOf(AppRoute.SignIn, AppRoute.SignUp) -> {
                navController.navigate(AppRoute.SignIn) {
                    popUpTo(AppRoute.Home) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = if (currentUser != null) AppRoute.Home else AppRoute.SignIn,
        enterTransition = { fadeIn(tween(100)) },
        exitTransition = { fadeOut(tween(100)) },
        popEnterTransition = { fadeIn(tween(100)) },
        popExitTransition = { fadeOut(tween(100)) }
    ) {
        composable(AppRoute.SignIn) {
                SignInScreen(
                    onSignUpClick = { navigate(AppRoute.SignUp) },
                    onSignInSuccess = { navigateHomeAfterAuth() }
                )
        }
        composable(AppRoute.SignUp) {
                SignUpScreen(
                    onSignInClick = { navController.popBackStack() },
                    onSignUpSuccess = { navigateHomeAfterAuth() }
                )
        }
        composable(AppRoute.Home) {
                HomeScreen(
                    onNavigateToAccount = { navigateTab(AppRoute.Account) },
                    onNavigateToSettings = { navigateTab(AppRoute.Settings) },
                    onNavigateToTrial = { navigate(AppRoute.Trial) },
                    onNavigateToPricing = { navigate(AppRoute.Pricing.replace("{deviceCount}", "2")) },
                    onNavigateToSupport = { navigate(AppRoute.Support.replace("{origin}", "home")) },
                    onLogOut = { logout() }
                )
        }
        composable(AppRoute.Settings) {
                SettingsScreen(
                    onBackClick = { navController.popBackStack() },
                    onNavigateToHome = { navigateTab(AppRoute.Home) },
                    onNavigateToAccount = { navigateTab(AppRoute.Account) },
                    onNavigateToAdvancedSettings = { navigate(AppRoute.AdvancedSettings) }
                )
        }
        composable(AppRoute.AdvancedSettings) {
                AdvancedSettingsScreen(
                    onBackClick = { navController.popBackStack() },
                    onNavigateToHome = { navigateTab(AppRoute.Home) },
                    onNavigateToSettings = { navigateTab(AppRoute.Settings) },
                    onNavigateToAccount = { navigateTab(AppRoute.Account) },
                    onNavigateToSplitTunneling = { navigate(AppRoute.SplitTunneling) }
                )
        }
        composable(AppRoute.SplitTunneling) {
                SplitTunnelingScreen(
                    onBackClick = { navController.popBackStack() },
                    onNavigateToHome = { navigateTab(AppRoute.Home) },
                    onNavigateToSettings = { navigateTab(AppRoute.Settings) },
                    onNavigateToAccount = { navigateTab(AppRoute.Account) }
                )
        }
        composable(AppRoute.Account) {
                AccountScreen(
                    onBackClick = { navController.popBackStack() },
                    onNavigateToHome = { navigateTab(AppRoute.Home) },
                    onNavigateToSettings = { navigateTab(AppRoute.Settings) },
                    onNavigateToDevices = { navigate(AppRoute.Devices) },
                    onNavigateToRenewal = { navigate(AppRoute.Renewal) },
                    onNavigateToSupport = { navigate(AppRoute.Support.replace("{origin}", "account")) },
                    onNavigateToTrial = { navigate(AppRoute.Trial) },
                    onNavigateToPricing = { navigate(AppRoute.Pricing.replace("{deviceCount}", "2")) },
                    onNavigateToWhitelist = { navigate(AppRoute.Whitelist) },
                    onLogOut = { logout() }
                )
        }
        composable(AppRoute.Devices) {
                DevicesScreen(
                    onBackClick = { navController.popBackStack() },
                    onNavigateToHome = { navigateTab(AppRoute.Home) },
                    onNavigateToSettings = { navigateTab(AppRoute.Settings) },
                    onNavigateToAccount = { navigateTab(AppRoute.Account) },
                    onNavigateToPricing = { devices -> navigate(AppRoute.Pricing.replace("{deviceCount}", devices.toString())) }
                )
        }
        composable(AppRoute.Renewal) {
                RenewalScreen(
                    onBackClick = { navController.popBackStack() },
                    onNavigateToHome = { navigateTab(AppRoute.Home) },
                    onNavigateToSettings = { navigateTab(AppRoute.Settings) },
                    onNavigateToAccount = { navigateTab(AppRoute.Account) },
                    onNavigateToPricing = { devices -> navigate(AppRoute.Pricing.replace("{deviceCount}", devices.toString())) }
                )
        }
        composable(
            route = AppRoute.Support,
            arguments = listOf(navArgument("origin") { type = NavType.StringType })
        ) { entry ->
            val origin = entry.arguments?.getString("origin")
            val originTab = if (origin == "home") {
                com.example.bymevpn.components.BottomNavTab.Home
            } else {
                com.example.bymevpn.components.BottomNavTab.Account
            }
                SupportScreen(
                    onBackClick = { navController.popBackStack() },
                    onNavigateToHome = { navigateTab(AppRoute.Home) },
                    onNavigateToSettings = { navigateTab(AppRoute.Settings) },
                    onNavigateToAccount = { navigateTab(AppRoute.Account) },
                    originTab = originTab
                )
        }
        composable(AppRoute.Trial) {
                TrialScreen(
                    onBackClick = { navController.popBackStack() },
                    onChoosePlanClick = { navigate(AppRoute.Pricing.replace("{deviceCount}", "2")) }
                )
        }
        composable(AppRoute.Whitelist) {
                WhitelistScreen(
                    onBackClick = { navController.popBackStack() },
                    onChoosePlanClick = { navigate(AppRoute.Pricing.replace("{deviceCount}", "2")) }
                )
        }
        composable(
            route = AppRoute.Pricing,
            arguments = listOf(navArgument("deviceCount") { type = NavType.IntType; defaultValue = 2 })
        ) { entry ->
                PricingScreen(
                    onBackClick = { navController.popBackStack() },
                    initialDeviceCount = entry.arguments?.getInt("deviceCount") ?: 2
                )
        }
    }
}
