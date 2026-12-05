package com.wolfberserkr.huginn.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the stored session stands.
 * - [SIGNED_IN]: a session exists. This includes signed-in-but-offline (the token could not be refreshed for lack
 *   of network): show the cache, never the login screen.
 * - [SIGNED_OUT]: no session, or it is known to be gone (signed out, refresh token revoked, rejected by the server).
 * - [UNKNOWN]: the session is still loading or refreshing; treat like signed in (show the cache) but do not call out.
 */
enum class SessionState { SIGNED_IN, SIGNED_OUT, UNKNOWN }

/**
 * Process-wide "the session is gone" signal that routes the app back to the login screen and the widget to
 * "Sign in". Raised when the server rejects the session (after one refresh), when the auth library signs out, or
 * when a background refresh ends SIGNED_OUT; cleared by a fresh sign-in.
 */
class AuthGate {
    private val _signedOut = MutableStateFlow(false)
    val signedOut: StateFlow<Boolean> = _signedOut.asStateFlow()

    fun markSignedOut() {
        _signedOut.value = true
    }

    fun markSignedIn() {
        _signedOut.value = false
    }
}
