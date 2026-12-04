package com.wolfberserkr.huginn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.wolfberserkr.huginn.ui.AppNav
import com.wolfberserkr.huginn.ui.login.LoginScreen
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.HuginnTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HuginnTheme {
                Root()
            }
        }
    }
}

@Composable
private fun Root() {
    // null = still checking the persisted session.
    var signedIn by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { signedIn = runCatching { AppGraph.api.isSignedIn() }.getOrDefault(false) }
    when (signedIn) {
        null -> Box(Modifier.fillMaxSize().background(Black))
        false -> LoginScreen(AppGraph.api) { signedIn = true }
        true -> AppNav()
    }
}
