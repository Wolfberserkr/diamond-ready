package com.wolfberserkr.huginn.core.data

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AuthGateTest {
    @Test fun startsOpenRaisedBySignOutClearedBySignIn() {
        val gate = AuthGate()
        assertFalse(gate.signedOut.value)
        gate.markSignedOut()
        assertTrue(gate.signedOut.value)
        gate.markSignedOut() // idempotent
        assertTrue(gate.signedOut.value)
        gate.markSignedIn()
        assertFalse(gate.signedOut.value)
    }
}
