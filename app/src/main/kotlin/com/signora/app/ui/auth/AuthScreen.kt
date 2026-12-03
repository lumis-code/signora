package com.signora.app.ui.auth

import com.signora.app.ui.designsystem.SecondaryButton
import com.signora.app.ui.designsystem.PrimaryButton
import com.signora.app.data.auth.AuthError
import com.signora.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.signora.app.data.auth.AuthRepository
import kotlinx.coroutines.launch

/**
 * Вход и регистрация. Сейчас только интерфейс: AuthRepository — заглушка
 * без сервера. Подключение Supabase не потребует менять этот экран.
 */
@Composable
fun AuthScreen(auth: AuthRepository, onSignedIn: () -> Unit, startInSignIn: Boolean = false) {
    var isSignUp by rememberSaveable { mutableStateOf(!startInSignIn) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun submit() {
        busy = true
        error = null
        scope.launch {
            val result = if (isSignUp) auth.signUp(name, email, password) else auth.signIn(email, password)
            busy = false
            result.onSuccess { onSignedIn() }.onFailure { error = it.message }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(
            if (isSignUp) stringResource(R.string.auth_signup_title) else stringResource(R.string.auth_welcome_back),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(24.dp))

        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = isSignUp,
                onClick = { isSignUp = true; error = null },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
            ) { Text(stringResource(R.string.auth_signup)) }
            SegmentedButton(
                selected = !isSignUp,
                onClick = { isSignUp = false; error = null },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) { Text(stringResource(R.string.auth_signin)) }
        }
        Spacer(Modifier.height(16.dp))

        if (isSignUp) {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.auth_name)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
        }
        OutlinedTextField(
            value = email, onValueChange = { email = it }, label = { Text(stringResource(R.string.auth_email)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it }, label = { Text(stringResource(R.string.auth_password)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(authErrorText(it), color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(
            if (isSignUp) stringResource(R.string.auth_do_signup) else stringResource(R.string.auth_do_signin),
            ::submit,
            enabled = !busy,
        )
        Spacer(Modifier.height(8.dp))
        SecondaryButton(
            stringResource(R.string.auth_guest),
            { scope.launch { auth.continueAsGuest(); onSignedIn() } },
            enabled = !busy,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.auth_local_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun authErrorText(code: String): String = when (code) {
    AuthError.NAME_REQUIRED -> stringResource(R.string.auth_err_name)
    AuthError.EMAIL_INVALID -> stringResource(R.string.auth_err_email)
    AuthError.PASSWORD_SHORT -> stringResource(R.string.auth_err_password)
    else -> code
}
