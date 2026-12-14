package com.example.faceattendance.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** Shows a username + temporary password so the admin can hand them over. */
@Composable
fun CredentialsCard(credentials: Credentials, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Login credentials", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Username", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(credentials.email, fontFamily = FontFamily.Monospace)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Temp password", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(credentials.password, fontFamily = FontFamily.Monospace)
            }
            Text(
                "Shown only now. The user must set a new password at first login.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = {
                    clipboard.setText(
                        AnnotatedString("Username: ${credentials.email}\nPassword: ${credentials.password}")
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null)
                Text("  Copy")
            }
        }
    }
}

@Composable
fun CredentialsDialog(title: String, credentials: Credentials, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = { CredentialsCard(credentials) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}
