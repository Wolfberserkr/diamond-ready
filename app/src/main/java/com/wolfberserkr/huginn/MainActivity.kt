package com.wolfberserkr.huginn

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.wolfberserkr.huginn.core.data.SessionState
import com.wolfberserkr.huginn.core.ui.EXTRA_TAB
import com.wolfberserkr.huginn.core.ui.tabForExtra
import com.wolfberserkr.huginn.core.ui.tabForLaunch
import com.wolfberserkr.huginn.ui.AppNav
import com.wolfberserkr.huginn.ui.login.LoginScreen
import com.wolfberserkr.huginn.ui.theme.Black
import com.wolfberserkr.huginn.ui.theme.HuginnTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    /** A tab a widget asked for (Stats from the stats widget); AppNav selects it once and clears it. */
    private val tabRequest = MutableStateFlow<Int?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Only on a fresh start: after a rotation the saved tab wins over the launch intent.
        if (savedInstanceState == null) {
            val fromHistory = (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
            tabRequest.value = tabForLaunch(intent?.getStringExtra(EXTRA_TAB), fromHistory)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // Result ignored: without the permission, notifications are simply skipped.
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            HuginnTheme {
                val tab by tabRequest.collectAsState()
                Root(tab) { tabRequest.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        tabForExtra(intent.getStringExtra(EXTRA_TAB))?.let { tabRequest.value = it }
    }
}

/** How long launch waits for the stored session before showing the cached Today screen anyway. */
private const val SESSION_CHECK_MS = 5_000L

@Composable
private fun Root(tabRequest: Int?, onTabShown: () -> Unit) {
    // null = still checking the persisted session (at most SESSION_CHECK_MS).
    var session by remember { mutableStateOf<SessionState?>(null) }
    // Raised when the session is revoked or rejected while the app runs (e.g. a global sign-out elsewhere).
    val signedOut by AppGraph.authGate.signedOut.collectAsState()
    LaunchedEffect(Unit) {
        session = try {
            withTimeoutOrNull(SESSION_CHECK_MS) { AppGraph.api.sessionState() } ?: SessionState.UNKNOWN
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SessionState.UNKNOWN
        }
    }
    when {
        session == null -> Box(Modifier.fillMaxSize().background(Black))
        // Only a definite sign-out shows login. SIGNED_IN (possibly offline) and UNKNOWN (still loading or
        // refreshing, e.g. no network) show the cached Today screen.
        signedOut || session == SessionState.SIGNED_OUT -> LoginScreen(AppGraph.api) { session = SessionState.SIGNED_IN }
        else -> AppNav(tabRequest = tabRequest, onTabShown = onTabShown)
    }
}
