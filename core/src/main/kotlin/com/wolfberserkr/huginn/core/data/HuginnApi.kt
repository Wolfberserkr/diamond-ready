package com.wolfberserkr.huginn.core.data

import kotlinx.serialization.Serializable

@Serializable
data class WeighIn(val date: String, val kg: Double)

interface HuginnApi {
    suspend fun signIn(email: String, password: String)
    suspend fun isSignedIn(): Boolean

    /** Latest [days] `huginn_days` rows (newest first) plus `huginn_stats`. `fetchedAt` is set by the caller. */
    suspend fun fetchSnapshot(days: Int = 30): Snapshot

    /**
     * Events with `send_after > after` (all when null) and `send_after <= now`, ordered by `send_after` ascending.
     * Callers advance the cursor to the max `sendAfter` seen; a `created_at` cursor would drop events held for quiet hours.
     */
    suspend fun eventsSince(after: String?): List<EventRow>

    /** POST huginn `{action:"tick"}`; returns the recomputed day row, or null when the server has none. */
    suspend fun tick(itemId: String, done: Boolean): DayRow?

    /** POST huginn `{action:"weights"}`; returns the number of weigh-ins the server added. */
    suspend fun uploadWeights(weighIns: List<WeighIn>): Int

    /** POST huginn `{action:"compute"}`. */
    suspend fun compute()
}
