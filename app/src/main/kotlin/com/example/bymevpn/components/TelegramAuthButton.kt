package com.example.bymevpn.components

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bymevpn.data.AccountRepository
import com.example.bymevpn.data.auth.TelegramAuthPollPolicy
import com.example.bymevpn.data.api.ApiError
import com.example.bymevpn.data.api.TelegramSessionResponse
import com.example.bymevpn.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TelegramAuthButton(
    isRu: Boolean,
    onSuccess: () -> Unit,
    enabled: Boolean = true,
    onAuthStateChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<TelegramSessionResponse?>(null) }
    var isStarting by remember { mutableStateOf(false) }
    var waitSeconds by remember { mutableIntStateOf(600) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var statusText by remember { mutableStateOf<String?>(null) }

    fun openTelegram(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(
                context,
                if (isRu) "Не удалось открыть Telegram. Установите приложение или откройте ссылку вручную."
                else "Could not open Telegram. Install the app or open the link manually.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun cancelSession() {
        val token = session?.sessionToken
        session = null
        onAuthStateChanged(false)
        if (!token.isNullOrBlank()) {
            scope.launch { AccountRepository.cancelTelegramAuthSession(context, token) }
        }
    }

    LaunchedEffect(session?.sessionToken) {
        val activeToken = session?.sessionToken ?: return@LaunchedEffect
        startedAt = SystemClock.elapsedRealtime()
        statusText = if (isRu) "Ожидаем подтверждение в Telegram…" else "Waiting for Telegram confirmation…"
        var pollAttempts = 0
        while (true) {
            delay(
                if (pollAttempts < 8) TelegramAuthPollPolicy.POLL_INTERVAL_MS
                else 2_400L
            )
            pollAttempts++
            val remaining = (600L - (SystemClock.elapsedRealtime() - startedAt) / 1000L)
                .coerceAtLeast(0L).toInt()
            waitSeconds = remaining
            if (remaining <= 0) {
                val message = if (isRu) "Срок входа истёк. Начните заново." else "Sign-in expired. Start again."
                statusText = message
                AccountRepository.cancelTelegramAuthSession(context, activeToken)
                session = null
                onAuthStateChanged(false)
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                return@LaunchedEffect
            }

            val result = AccountRepository.checkTelegramAuthSession(context, activeToken)
            val user = result.getOrNull()
            if (result.isSuccess && user != null) {
                session = null
                onAuthStateChanged(false)
                onSuccess()
                return@LaunchedEffect
            }
            val failure = result.exceptionOrNull()
            if (failure is ApiError && failure.code == "SESSION_EXPIRED") {
                val message = if (isRu) "Ссылка для входа уже истекла. Начните заново." else "This sign-in link has expired. Start again."
                statusText = message
                session = null
                onAuthStateChanged(false)
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                return@LaunchedEffect
            }
            statusText = if (failure != null) {
                if (isRu) "Не удалось проверить вход. Повторяем запрос…" else "Could not check sign-in. Retrying…"
            } else {
                if (isRu) "Подтвердите вход в боте" else "Confirm sign-in in the bot"
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 52.dp else 58.dp)
            .clip(RoundedCornerShape(if (compact) 13.dp else 17.dp))
            .background(AppColors.BgSurface)
            .border(1.dp, AppColors.BorderAccent, RoundedCornerShape(17.dp))
            .clickable(enabled = enabled && !isStarting && session == null, role = Role.Button) {
                isStarting = true
                onAuthStateChanged(true)
                scope.launch {
                    val result = AccountRepository.createTelegramAuthSession(context)
                    isStarting = false
                    result.onSuccess { created ->
                        waitSeconds = 600
                        statusText = if (isRu) "Ожидаем подтверждение в Telegram…" else "Waiting for Telegram confirmation…"
                        openTelegram(created.botUrl)
                        session = created
                    }.onFailure {
                        onAuthStateChanged(false)
                        val message = if (isRu) "Не удалось начать вход через Telegram. Попробуйте ещё раз."
                        else "Could not start Telegram sign-in. Try again."
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = if (isRu) "Продолжить через Telegram" else "Continue with Telegram"
            },
        contentAlignment = Alignment.Center
    ) {
        if (isStarting) {
            CircularProgressIndicator(
                color = AppColors.SkyBlue,
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PaperPlaneIcon(color = AppColors.SkyBlue, size = 22.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (compact) "Telegram" else if (isRu) "Продолжить через Telegram" else "Continue with Telegram",
                    color = AppColors.TextPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    session?.let { active ->
        TelegramSignInDialog(
            isRu = isRu,
            statusText = statusText,
            waitSeconds = waitSeconds,
            onOpenTelegramAgain = { openTelegram(active.botUrl) },
            onCancel = { cancelSession() }
        )
    }
}
