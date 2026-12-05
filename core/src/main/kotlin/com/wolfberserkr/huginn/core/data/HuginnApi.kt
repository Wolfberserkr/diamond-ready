package com.wolfberserkr.huginn.core.data

import kotlinx.serialization.Serializable

@Serializable
data class WeighIn(val date: String, val kg: Double)

interface HuginnApi {
    suspend fun signIn(email: String, password: String)

    /**
     * Waits for the persisted session to load and reports it. A stored session whose refresh failed for lack of
     * network is [SessionState.SIGNED_IN] (offline), not signed out. Callers bound the wait with a timeout and treat
     * a timeout as [SessionState.UNKNOWN].
     */
    suspend fun sessionState(): SessionState

    /**
     * Latest [days] `huginn_days` rows (newest first), `huginn_stats`, and the owner's weigh-ins from the oldest fetched
     * day on. `fetchedAt` is set by the caller; `bodyFat` is left empty (it comes from the phone).
     */
    suspend fun fetchSnapshot(days: Int = 90): Snapshot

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
