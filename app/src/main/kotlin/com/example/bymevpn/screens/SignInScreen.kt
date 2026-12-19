package com.example.bymevpn.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun SignInScreen(
    onSignUpClick: () -> Unit = {},
    onSignInSuccess: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    EmailOtpAuthContent(
        mode = EmailOtpScreenMode.SIGN_IN,
        onSwitchMode = onSignUpClick,
        onSuccess = onSignInSuccess,
        modifier = modifier
    )
}
