package com.example.faceattendance.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.faceattendance.data.model.UserProfile
import com.example.faceattendance.ui.common.PasswordField

/**
 * @param forced true on first login (mustChangePassword): back is blocked and the only
 *               alternative to changing the password is signing out.
 * @param onDone called with the refreshed profile after a successful change.
 * @param onExit forced: sign out and go to login; not forced: just go back.
 */
@Composable
fun ChangePasswordScreen(
    forced: Boolean,
    onDone: (UserProfile) -> Unit,
    onExit: () -> Unit,
    viewModel: ChangePasswordViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    BackHandler(enabled = forced) { /* blocked: user must change password or sign out */ }

    LaunchedEffect(Unit) {
        viewModel.done.collect { onDone(it) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (forced) "Set a new password" else "Change password",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                if (forced) {
                    "For your security, replace the temporary password before continuing."
                } else {
                    "Enter your current password, then choose a new one."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            PasswordField(
                value = state.current,
                onValueChange = viewModel::onCurrentChange,
                label = if (forced) "Temporary password" else "Current password",
                enabled = !state.loading,
                onImeAction = { focus.moveFocus(FocusDirection.Down) }
            )
            PasswordField(
                value = state.newPassword,
                onValueChange = viewModel::onNewChange,
                label = "New password",
                enabled = !state.loading,
                onImeAction = { focus.moveFocus(FocusDirection.Down) }
            )
            PasswordField(
                value = state.confirm,
                onValueChange = viewModel::onConfirmChange,
                label = "Confirm new password",
                enabled = !state.loading,
                imeAction = ImeAction.Done,
                onImeAction = {
                    focus.clearFocus()
                    viewModel.submit()
                }
            )
            Text(
                "At least ${PasswordRules.MIN_LENGTH} characters, with a letter and a number.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = {
                    focus.clearFocus()
                    viewModel.submit()
                },
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Update password")
                }
            }
            TextButton(
                onClick = {
                    if (forced) viewModel.signOut()
                    onExit()
                },
                enabled = !state.loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (forced) "Sign out" else "Cancel")
            }
        }
    }
}
