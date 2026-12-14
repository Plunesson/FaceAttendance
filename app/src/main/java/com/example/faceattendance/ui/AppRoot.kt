package com.example.faceattendance.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.faceattendance.ui.navigation.AppNavHost

/**
 * Root container. Each screen owns its Scaffold and window insets (role home screens have their
 * own top/bottom bars), so no outer Scaffold here to avoid double inset padding.
 */
@Composable
fun AppRoot() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        AppNavHost()
    }
}
