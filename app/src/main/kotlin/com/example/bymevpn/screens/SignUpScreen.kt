package com.example.bymevpn.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun SignUpScreen(
    onSignInClick: () -> Unit = {},
    onSignUpSuccess: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    EmailOtpAuthContent(
        mode = EmailOtpScreenMode.SIGN_UP,
        onSwitchMode = onSignInClick,
        onSuccess = onSignUpSuccess,
        modifier = modifier
    )
}
