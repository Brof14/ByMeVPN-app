package com.example.bymevpn.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bymevpn.components.EyeIcon
import com.example.bymevpn.components.GoogleLogoIcon
import com.example.bymevpn.components.LockIcon
import com.example.bymevpn.components.MailIcon
import com.example.bymevpn.components.TelegramAuthButton
import com.example.bymevpn.data.AccountRepository
import com.example.bymevpn.data.LocaleManager
import com.example.bymevpn.data.api.AccountActionErrorMessages
import com.example.bymevpn.theme.AppColors
import kotlinx.coroutines.launch

private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

@Composable
fun SignUpScreen(
    onSignInClick: () -> Unit = {},
    onSignUpSuccess: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentLanguage by LocaleManager.currentLanguage.collectAsState()
    val isRu = remember(currentLanguage) { LocaleManager.isRussian(language = currentLanguage) }
    val googleSignInAvailable by AccountRepository.googleSignInAvailable.collectAsState()
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val scrollState = rememberScrollState()
    val snackbarHostState = remember { SnackbarHostState() }

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    var emailError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var confirmError by remember { mutableStateOf<String?>(null) }
    var authError by remember { mutableStateOf<String?>(null) }
    var isEmailLoading by remember { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var isTelegramLoading by remember { mutableStateOf(false) }
    var verificationRequired by remember { mutableStateOf(false) }
    var verificationEmail by remember { mutableStateOf("") }
    var verificationCode by remember { mutableStateOf("") }
    var verificationError by remember { mutableStateOf<String?>(null) }
    var isVerifyingCode by remember { mutableStateOf(false) }
    var isResendingCode by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AccountRepository.prefetchGoogleSignInNonce(context)
    }



    fun submitSignUp() {
        focusManager.clearFocus()
        val trimmed = email.trim()
        var valid = true

        if (trimmed.isEmpty() || !EMAIL_REGEX.matches(trimmed)) {
            emailError = if (isRu) "Введите корректный email" else "Please enter a valid email"
            valid = false
        } else {
            emailError = null
        }

        if (password.length !in 10..128) {
            passwordError = if (isRu) "Пароль должен содержать от 10 до 128 символов" else "Password must contain 10 to 128 characters"
            valid = false
        } else {
            passwordError = null
        }

        if (confirmPassword != password) {
            confirmError = if (isRu) "Пароли не совпадают" else "Passwords do not match"
            valid = false
        } else {
            confirmError = null
        }

        if (valid) {
            isEmailLoading = true
            authError = null
            scope.launch {
                val result = AccountRepository.registerWithEmail(context, trimmed, password)
                isEmailLoading = false
                if (result.isSuccess) {
                    val registration = result.getOrNull()
                    if (registration?.verificationRequired == true) {
                        verificationRequired = true
                        verificationEmail = registration.email.ifBlank { trimmed }
                        verificationCode = ""
                        verificationError = null
                    } else {
                        onSignUpSuccess()
                    }
                } else {
                    val raw = result.exceptionOrNull()?.message
                        ?: (if (isRu) "Ошибка регистрации" else "Registration failed")
                    authError = raw.replace(Regex("^\\[[A-Za-z0-9_]+\\]\\s*"), "")
                }
            }
        }
    }




 
    fun verifyEmailCode() {
        if (!verificationCode.matches(Regex("^[0-9]{6}$"))) {
            verificationError = if (isRu) "Введите шестизначный код из письма" else "Enter the six-digit code from your email"
            return
        }
        isVerifyingCode = true
        verificationError = null
        scope.launch {
            val result = AccountRepository.verifyEmailRegistrationCode(context, verificationEmail, verificationCode)
            isVerifyingCode = false
            if (result.isSuccess) {
                onSignUpSuccess()
            } else {
                val raw = result.exceptionOrNull()?.message
                    ?: if (isRu) "Не удалось подтвердить email" else "Could not verify email"
                verificationError = raw.replace(Regex("^\\[[A-Za-z0-9_]+\\]\\s*"), "")
            }
        }
    }

    fun resendEmailCode() {
        if (isResendingCode) return
        isResendingCode = true
        verificationError = null
        scope.launch {
            val result = AccountRepository.resendEmailVerificationCode(context, verificationEmail)
            isResendingCode = false
            verificationError = if (result.isSuccess) {
                if (isRu) "Если адрес ожидает подтверждения, новый код отправлен."
                else "A new code has been sent if this address is awaiting verification."
            } else {
                if (isRu) "Не удалось отправить код. Попробуйте позже." else "Could not send the code. Try again later."
            }
        }
    }

    val anyLoading = isEmailLoading || isGoogleLoading || isVerifyingCode || isResendingCode || isTelegramLoading

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = AppColors.BgCanvas,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(bottom = 24.dp))
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(AppColors.BgCanvas)
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            val compactScreen = maxHeight < 680.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AuthBrandPanel(compact = compactScreen)

                Spacer(modifier = Modifier.height(if (compactScreen) 16.dp else 22.dp))

                Text(
                    text = if (isRu) "Создать аккаунт" else "Create account",
                    color = AppColors.TextPrimary,
                    fontSize = if (compactScreen) 30.sp else 34.sp,
                    lineHeight = if (compactScreen) 36.sp else 40.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = if (isRu) "Один аккаунт для всех ваших устройств" else "One account for all your devices",
                    color = AppColors.TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp
                )

                if (!verificationRequired) {
                    TelegramAuthButton(
                        isRu = isRu,
                        onSuccess = onSignUpSuccess,
                        enabled = !anyLoading,
                        onAuthStateChanged = { isTelegramLoading = it }
                    )
                    Text(
                        text = if (isRu) "Уже есть подписка в Telegram-боте? Используйте вход через Telegram."
                        else "Already subscribed through the Telegram bot? Continue with Telegram.",
                        color = AppColors.TextMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = AppColors.BorderSubtle, thickness = 1.dp)
                        Text(
                            text = if (isRu) "или создайте аккаунт по email" else "or create an account with email",
                            color = AppColors.TextMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        HorizontalDivider(modifier = Modifier.weight(1f), color = AppColors.BorderSubtle, thickness = 1.dp)
                    }
                    Spacer(modifier = Modifier.height(if (compactScreen) 18.dp else 24.dp))

                    SignUpInputField(
                    value = email,
                    onValueChange = {
                        email = it
                        emailError = null
                        authError = null
                    },
                    hintText = if (isRu) "Email" else "Email",
                    leadingIcon = {
                        MailIcon(
                            color = if (emailError != null) AppColors.StatusError else AppColors.TextMuted,
                            size = 22.dp
                        )
                    },
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                    isError = emailError != null
                )

                if (emailError != null) {
                    Text(
                        text = emailError.orEmpty(),
                        color = AppColors.StatusError,
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 5.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                SignUpInputField(
                    value = password,
                    onValueChange = {
                        password = it
                        passwordError = null
                        authError = null
                    },
                    hintText = if (isRu) "Пароль (от 10 символов)" else "Password (10+ characters)",
                    leadingIcon = {
                        LockIcon(
                            color = if (passwordError != null) AppColors.StatusError else AppColors.TextMuted,
                            size = 22.dp
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.size(48.dp).semantics {
                                contentDescription = if (passwordVisible) {
                                    if (isRu) "Скрыть пароль" else "Hide password"
                                } else {
                                    if (isRu) "Показать пароль" else "Show password"
                                }
                            }
                        ) {
                            EyeIcon(visible = passwordVisible, color = AppColors.TextMuted, size = 21.dp)
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next,
                    isError = passwordError != null
                )

                if (passwordError != null) {
                    Text(
                        text = passwordError.orEmpty(),
                        color = AppColors.StatusError,
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 5.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                SignUpInputField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        confirmError = null
                        authError = null
                    },
                    hintText = if (isRu) "Повторите пароль" else "Confirm password",
                    leadingIcon = {
                        LockIcon(
                            color = if (confirmError != null) AppColors.StatusError else AppColors.TextMuted,
                            size = 22.dp
                        )
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                    onImeAction = { submitSignUp() },
                    isError = confirmError != null
                )

                if (confirmError != null) {
                    Text(
                        text = confirmError.orEmpty(),
                        color = AppColors.StatusError,
                        fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 5.dp)
                    )
                }

                if (authError != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColors.BadgeRedBg)
                            .border(1.dp, AppColors.StatusError.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Text(
                            text = authError.orEmpty(),
                            color = AppColors.BadgeRedText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(AppColors.White)
                        .clickable(enabled = !anyLoading) { submitSignUp() },
                    contentAlignment = Alignment.Center
                ) {
                    if (isEmailLoading) {
                        CircularProgressIndicator(
                            color = AppColors.BgCanvas,
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = if (isRu) "Создать аккаунт" else "Create account",
                            color = AppColors.BgCanvas,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp
                        )
                    }
                }

                } else {
                    Text(
                        text = if (isRu) "Проверьте почту" else "Check your email",
                        color = AppColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isRu) "Введите код из письма, отправленного на $verificationEmail. Код действует 10 минут."
                        else "Enter the code sent to $verificationEmail. It is valid for 10 minutes.",
                        color = AppColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                    SignUpInputField(
                        value = verificationCode,
                        onValueChange = { value ->
                            verificationCode = value.filter { it.isDigit() }.take(6)
                            verificationError = null
                        },
                        hintText = if (isRu) "Шестизначный код" else "Six-digit code",
                        leadingIcon = {
                            MailIcon(
                                color = if (verificationError != null) AppColors.StatusError else AppColors.TextMuted,
                                size = 22.dp
                            )
                        },
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                        onImeAction = { verifyEmailCode() },
                        isError = verificationError != null
                    )
                    if (verificationError != null) {
                        val isInformational = verificationError.orEmpty().contains("отправлен") ||
                            verificationError.orEmpty().contains("sent")
                        Text(
                            text = verificationError.orEmpty(),
                            color = if (isInformational) AppColors.TextSecondary else AppColors.StatusError,
                            fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier.fillMaxWidth().height(58.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppColors.White)
                            .clickable(enabled = !anyLoading) { verifyEmailCode() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isVerifyingCode) {
                            CircularProgressIndicator(color = AppColors.BgCanvas, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                text = if (isRu) "Подтвердить email" else "Verify email",
                                color = AppColors.BgCanvas,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !anyLoading) { resendEmailCode() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = if (isResendingCode) {
                                if (isRu) "Отправляем…" else "Sending…"
                            } else {
                                if (isRu) "Отправить код повторно" else "Resend code"
                            },
                            color = AppColors.SkyBlue,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            .clickable(enabled = !anyLoading) {
                                verificationRequired = false
                                verificationEmail = ""
                                verificationCode = ""
                                verificationError = null
                            },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isRu) "Изменить email" else "Change email",
                            color = AppColors.TextMuted,
                            fontSize = 12.5.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (compactScreen) 20.dp else 26.dp))

                if (!verificationRequired && googleSignInAvailable == true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f), color = AppColors.BorderSubtle, thickness = 1.dp)
                    Text(
                        text = if (isRu) "или создать аккаунт через" else "or sign up with",
                        color = AppColors.TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    HorizontalDivider(modifier = Modifier.weight(1f), color = AppColors.BorderSubtle, thickness = 1.dp)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (googleSignInAvailable == true) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(58.dp)
                                .clip(RoundedCornerShape(17.dp))
                                .background(AppColors.BgSurface)
                                .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(17.dp))
                                .clickable(enabled = !anyLoading) {
                                    focusManager.clearFocus()
                                    isGoogleLoading = true
                                    authError = null
                                    scope.launch {
                                        val result = AccountRepository.loginWithGoogle(context)
                                        isGoogleLoading = false
                                        if (result.isSuccess) {
                                            onSignUpSuccess()
                                        } else {
                                            val message = AccountActionErrorMessages.googleSignIn(result.exceptionOrNull(), isRu)
                                            authError = message.takeIf { it.isNotBlank() }
                                        }
                                    }
                                }
                                .testTag("google_login_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isGoogleLoading) {
                                CircularProgressIndicator(color = AppColors.TextPrimary, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    GoogleLogoIcon(size = 24.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Google",
                                        color = AppColors.TextPrimary,
                                        fontSize = 16.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                }

                }
                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onSignInClick)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isRu) "Уже есть аккаунт? " else "Already have an account? ",
                        color = AppColors.TextSecondary,
                        fontSize = 14.5.sp
                    )
                    Text(
                        text = if (isRu) "Войти" else "Sign In",
                        color = AppColors.SkyBlue,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun SignUpInputField(
    value: String,
    onValueChange: (String) -> Unit,
    hintText: String,
    leadingIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: () -> Unit = {},
    isError: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }

    val borderColor = when {
        isError -> AppColors.StatusError
        isFocused -> AppColors.SkyBlue
        else -> AppColors.BorderInput
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.BgInput)
            .border(1.dp, borderColor.copy(alpha = if (isFocused || isError) 0.9f else 0.38f), RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leadingIcon()
            Spacer(modifier = Modifier.width(11.dp))

            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = hintText,
                        color = AppColors.TextMuted,
                        fontSize = 16.sp
                    )
                }

                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = AppColors.TextPrimary,
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    visualTransformation = visualTransformation,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = imeAction
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onImeAction() },
                        onNext = { onImeAction() }
                    ),
                    cursorBrush = SolidColor(AppColors.SkyBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = hintText }
                        .onFocusChanged { isFocused = it.isFocused }
                )
            }

            if (trailingIcon != null) {
                trailingIcon()
            }
        }
    }
}
