package com.example.bymevpn.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bymevpn.components.GoogleLogoIcon
import com.example.bymevpn.components.MailIcon
import com.example.bymevpn.components.TelegramAuthButton
import com.example.bymevpn.data.AccountRepository
import com.example.bymevpn.data.LocaleManager
import com.example.bymevpn.theme.AppColors
import kotlinx.coroutines.launch

internal enum class EmailOtpScreenMode {
    SIGN_IN,
    SIGN_UP
}

@Composable
internal fun EmailOtpAuthContent(
    mode: EmailOtpScreenMode,
    onSwitchMode: () -> Unit,
    onSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentLanguage by LocaleManager.currentLanguage.collectAsState()
    val isRu = remember(currentLanguage) { LocaleManager.isRussian(language = currentLanguage) }
    val googleSignInAvailable by AccountRepository.googleSignInAvailable.collectAsState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val compactScreen = LocalConfiguration.current.screenHeightDp < 700
    val scrollState = rememberScrollState()

    var email by remember { mutableStateOf("") }
    var emailError by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var codeError by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    var authError by remember { mutableStateOf<String?>(null) }
    var verificationEmail by remember { mutableStateOf("") }
    var codeStep by remember { mutableStateOf(false) }

    var isEmailLoading by remember { mutableStateOf(false) }
    var isVerifyingCode by remember { mutableStateOf(false) }
    var isResendingCode by remember { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var isTelegramLoading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AccountRepository.prefetchGoogleSignInNonce(context)
    }

    val anyLoading = isEmailLoading || isVerifyingCode || isResendingCode ||
        isGoogleLoading || isTelegramLoading

    fun startEmailCode() {
        focusManager.clearFocus()
        val normalized = email.trim().lowercase()
        if (!EMAIL_PATTERN.matches(normalized)) {
            emailError = if (isRu) "Введите корректный email" else "Enter a valid email address"
            return
        }
        emailError = null
        authError = null
        infoMessage = null
        isEmailLoading = true
        scope.launch {
            val result = AccountRepository.requestEmailLoginCode(context, normalized)
            isEmailLoading = false
            if (result.isSuccess) {
                verificationEmail = normalized
                code = ""
                codeError = null
                infoMessage = null
                codeStep = true
            } else {
                authError = cleanAuthError(
                    result.exceptionOrNull()?.message,
                    isRu,
                    "Не удалось отправить код. Попробуйте позже.",
                    "Could not send the code. Try again later."
                )
            }
        }
    }

    fun verifyEmailCode() {
        if (!code.matches(Regex("^[0-9]{6}$"))) {
            codeError = if (isRu) "Введите шестизначный код из письма" else "Enter the six-digit code from your email"
            return
        }
        codeError = null
        infoMessage = null
        isVerifyingCode = true
        scope.launch {
            val result = AccountRepository.verifyEmailLoginCode(context, verificationEmail, code)
            isVerifyingCode = false
            if (result.isSuccess) {
                code = ""
                onSuccess()
            } else {
                codeError = cleanAuthError(
                    result.exceptionOrNull()?.message,
                    isRu,
                    "Код недействителен или истёк. Запросите новый.",
                    "The code is invalid or expired. Request a new one."
                )
            }
        }
    }

    fun resendEmailCode() {
        if (isResendingCode || verificationEmail.isBlank()) return
        isResendingCode = true
        codeError = null
        infoMessage = null
        scope.launch {
            val result = AccountRepository.resendEmailLoginCode(context, verificationEmail)
            isResendingCode = false
            if (result.isSuccess) {
                code = ""
                infoMessage = if (isRu) "Новый код отправлен." else "A new code has been sent."
            } else {
                codeError = cleanAuthError(
                    result.exceptionOrNull()?.message,
                    isRu,
                    "Не удалось отправить код. Попробуйте позже.",
                    "Could not resend the code. Try again later."
                )
            }
        }
    }

    fun startGoogleSignIn() {
        focusManager.clearFocus()
        authError = null
        isGoogleLoading = true
        scope.launch {
            val result = AccountRepository.loginWithGoogle(context)
            isGoogleLoading = false
            if (result.isSuccess) {
                onSuccess()
            } else {
                authError = cleanAuthError(
                    result.exceptionOrNull()?.message,
                    isRu,
                    "Не удалось войти через Google. Попробуйте ещё раз.",
                    "Google sign-in failed. Try again."
                )
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = AppColors.BgCanvas
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AppColors.BgCanvas)
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AuthBrandPanel(compact = compactScreen)

                Spacer(Modifier.height(if (compactScreen) 18.dp else 24.dp))

                Text(
                    text = when {
                        codeStep && isRu -> "Проверьте почту"
                        codeStep -> "Check your email"
                        mode == EmailOtpScreenMode.SIGN_UP && isRu -> "Создать аккаунт"
                        mode == EmailOtpScreenMode.SIGN_UP -> "Create account"
                        isRu -> "Вход в ByMeVPN"
                        else -> "Sign in to ByMeVPN"
                    },
                    color = AppColors.TextPrimary,
                    fontSize = if (compactScreen) 29.sp else 33.sp,
                    lineHeight = if (compactScreen) 35.sp else 39.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp
                )

                Spacer(Modifier.height(if (compactScreen) 18.dp else 22.dp))

                if (codeStep) {
                    Text(
                        text = if (isRu) {
                            "Введите шестизначный код, отправленный на $verificationEmail. Он действует 10 минут."
                        } else {
                            "Enter the six-digit code sent to $verificationEmail. It is valid for 10 minutes."
                        },
                        color = AppColors.TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                    )
                    Spacer(Modifier.height(20.dp))
                    OtpInputField(
                        value = code,
                        onValueChange = { value ->
                            code = value.filter(Char::isDigit).take(6)
                            codeError = null
                            infoMessage = null
                        },
                        hint = if (isRu) "Шестизначный код" else "Six-digit code",
                        testTag = "email_code_input",
                        error = codeError != null,
                        keyboardType = KeyboardType.Number
                    )
                    if (codeError != null) {
                        AuthInlineMessage(codeError.orEmpty(), isError = true)
                    }
                    if (infoMessage != null) {
                        AuthInlineMessage(infoMessage.orEmpty(), isError = false)
                    }
                    Spacer(Modifier.height(16.dp))
                    AuthPrimaryButton(
                        text = if (isVerifyingCode) "…" else if (isRu) "Подтвердить и войти" else "Verify and sign in",
                        loading = isVerifyingCode,
                        enabled = !anyLoading,
                        testTag = "verify_email_code_button",
                        onClick = { verifyEmailCode() }
                    )
                    Spacer(Modifier.height(10.dp))
                    AuthTextAction(
                        text = if (isResendingCode) "…" else if (isRu) "Отправить код повторно" else "Resend code",
                        enabled = !anyLoading,
                        onClick = { resendEmailCode() }
                    )
                    AuthTextAction(
                        text = if (isRu) "Изменить email" else "Change email",
                        enabled = !anyLoading,
                        onClick = {
                            codeStep = false
                            code = ""
                            codeError = null
                            authError = null
                            infoMessage = null
                        }
                    )
                } else {
                    TelegramAuthButton(
                        isRu = isRu,
                        onSuccess = onSuccess,
                        enabled = !anyLoading,
                        onAuthStateChanged = { isTelegramLoading = it }
                    )
                    Text(
                        text = if (isRu) {
                            "Подписка из Telegram-бота привязана к Telegram ID. Войдите через прежний Telegram-аккаунт."
                        } else {
                            "Subscriptions bought in the Telegram bot are linked to your Telegram ID. Use that Telegram account."
                        },
                        color = AppColors.TextMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)
                    )

                    if (googleSignInAvailable == true) {
                        AuthDivider(
                            text = if (isRu) "или продолжите через" else "or continue with",
                            modifier = Modifier.padding(vertical = 13.dp)
                        )
                        AuthGoogleButton(
                            isRu = isRu,
                            loading = isGoogleLoading,
                            enabled = !anyLoading,
                            onClick = { startGoogleSignIn() }
                        )
                    }

                    AuthDivider(
                        text = if (isRu) "или по email" else "or use email",
                        modifier = Modifier.padding(vertical = 16.dp)
                    )

                    OtpInputField(
                        value = email,
                        onValueChange = {
                            email = it
                            emailError = null
                            authError = null
                        },
                        hint = "Email",
                        testTag = "email_input",
                        error = emailError != null,
                        keyboardType = KeyboardType.Email
                    )
                    if (emailError != null) {
                        AuthInlineMessage(emailError.orEmpty(), isError = true)
                    }
                    if (authError != null) {
                        AuthInlineMessage(authError.orEmpty(), isError = true)
                    }
                    Spacer(Modifier.height(14.dp))
                    AuthPrimaryButton(
                        text = if (isEmailLoading) "…" else if (isRu) "Получить код" else "Send sign-in code",
                        loading = isEmailLoading,
                        enabled = !anyLoading,
                        testTag = if (mode == EmailOtpScreenMode.SIGN_UP) "signup_button" else "login_button",
                        onClick = { startEmailCode() }
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !anyLoading, role = Role.Button, onClick = onSwitchMode)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (mode == EmailOtpScreenMode.SIGN_UP) {
                                if (isRu) "Уже есть аккаунт? " else "Already have an account? "
                            } else {
                                if (isRu) "Новый пользователь? " else "New to ByMeVPN? "
                            },
                            color = AppColors.TextSecondary,
                            fontSize = 14.sp
                        )
                        Text(
                            text = if (mode == EmailOtpScreenMode.SIGN_UP) {
                                if (isRu) "Войти" else "Sign in"
                            } else {
                                if (isRu) "Создать аккаунт" else "Create account"
                            },
                            color = AppColors.SkyBlue,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OtpInputField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    testTag: String,
    error: Boolean,
    keyboardType: KeyboardType
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        error -> AppColors.StatusError
        focused -> AppColors.SkyBlue
        else -> AppColors.BorderInput
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.BgInput)
            .border(1.dp, borderColor.copy(alpha = if (focused || error) 0.9f else 0.38f), RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp)
            .testTag(testTag),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MailIcon(color = if (error) AppColors.StatusError else AppColors.TextMuted, size = 22.dp)
            Spacer(Modifier.width(11.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(hint, color = AppColors.TextMuted, fontSize = 16.sp)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = AppColors.TextPrimary,
                        fontSize = if (keyboardType == KeyboardType.Number) 22.sp else 16.5.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = if (keyboardType == KeyboardType.Number) TextAlign.Center else TextAlign.Start,
                        letterSpacing = if (keyboardType == KeyboardType.Number) 4.sp else 0.sp
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
                    cursorBrush = SolidColor(AppColors.SkyBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = hint }
                        .onFocusChanged { focused = it.isFocused }
                )
            }
        }
    }
}

@Composable
private fun AuthPrimaryButton(
    text: String,
    loading: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(if (enabled) AppColors.White else AppColors.White.copy(alpha = 0.55f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(testTag)
            .semantics { contentDescription = text },
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = AppColors.BgCanvas,
                modifier = Modifier.size(21.dp),
                strokeWidth = 2.dp
            )
        } else {
            Text(
                text = text,
                color = AppColors.BgCanvas,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AuthGoogleButton(
    isRu: Boolean,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(AppColors.BgSurface)
            .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(17.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag("google_login_button"),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = AppColors.TextPrimary,
                modifier = Modifier.size(19.dp),
                strokeWidth = 2.dp
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                GoogleLogoIcon(size = 22.dp)
                Spacer(Modifier.width(9.dp))
                Text(
                    "Google",
                    color = AppColors.TextPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun AuthDivider(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = AppColors.BorderSubtle, thickness = 1.dp)
        Text(text, color = AppColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp))
        HorizontalDivider(modifier = Modifier.weight(1f), color = AppColors.BorderSubtle, thickness = 1.dp)
    }
}

@Composable
private fun AuthInlineMessage(text: String, isError: Boolean) {
    Text(
        text = text,
        color = if (isError) AppColors.StatusError else AppColors.TextSecondary,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 7.dp)
    )
}

@Composable
private fun AuthTextAction(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = AppColors.SkyBlue, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
    }
}

private fun cleanAuthError(raw: String?, isRu: Boolean, ruFallback: String, enFallback: String): String {
    val value = raw?.replace(Regex("^\\[[A-Za-z0-9_]+\\]\\s*"), "")?.trim().orEmpty()
    return value.ifBlank { if (isRu) ruFallback else enFallback }
}

private val EMAIL_PATTERN = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
