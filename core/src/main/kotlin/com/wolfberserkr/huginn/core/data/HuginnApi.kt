package com.wolfberserkr.huginn.core.data

import kotlinx.serialization.Serializable

@Serializable
data class WeighIn(val date: String, val kg: Double)

/** The `chat` action's answer: the owner's stored message and Jarvis's reply. */
@Serializable
data class ChatExchange(val owner: ChatMsg, val jarvis: ChatMsg)

/** The `pull` action's answer: whether the Jarvis sync routine was fired, and when it runs next (ISO instant). */
@Serializable
data class PullResult(val fired: Boolean, val nextRunAt: String)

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

    // ── Sleipnir. Default bodies throw, so fakes that don't use them still compile. ──

    /**
     * POST huginn `{action:"chat", text, clientId}`. Idempotent on [clientId]: a retry returns the stored exchange.
     * While the first call for [clientId] is still being answered, the server answers 409: this throws
     * [HuginnApiException] with `status == 409`, and the reply arrives in `sleipnir_chat` (see [chatSince]).
     */
    suspend fun chat(text: String, clientId: String): ChatExchange = throw UnsupportedOperationException("chat")

    /** `sleipnir_chat` rows with `id > afterId`, oldest first, at most [limit]; when [afterId] is null, the newest [limit]. */
    suspend fun chatSince(afterId: Long?, limit: Int = 50): List<ChatMsg> = throw UnsupportedOperationException("chatSince")

    /** POST huginn `{action:"prefs"}` with every field of [prefs]; returns the stored row. */
    suspend fun savePrefs(prefs: SleipnirPrefs): SleipnirPrefs = throw UnsupportedOperationException("savePrefs")

    /** POST huginn `{action:"pull"}`: fire the Jarvis sync routine (when configured), then compute. */
    suspend fun pull(): PullResult = throw UnsupportedOperationException("pull")
}
