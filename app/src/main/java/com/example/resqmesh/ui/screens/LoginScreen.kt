package com.example.resqmesh.ui.screens

import androidx.compose.runtime.Composable

@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    onSkipLogin: () -> Unit
) {
    // Zero-cloud authentication required for off-grid disaster messaging.
    // Immediately renders Profile Identity Setup screen.
    ProfileScreen(onProfileComplete = onLoginSuccess)
}
