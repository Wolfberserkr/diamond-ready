package com.wolfberserkr.huginn.data

import android.util.Log
import com.wolfberserkr.huginn.BuildConfig
import com.wolfberserkr.huginn.core.data.AuthGate
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.HuginnApiException
import com.wolfberserkr.huginn.core.data.HuginnAuthException
import com.wolfberserkr.huginn.core.data.HuginnOfflineException
import com.wolfberserkr.huginn.core.data.HuginnJson
import com.wolfberserkr.huginn.core.data.InsightsRow
import com.wolfberserkr.huginn.core.data.PlanRow
import com.wolfberserkr.huginn.core.data.RideRow
import com.wolfberserkr.huginn.core.data.ShiftRow
import com.wolfberserkr.huginn.core.data.SessionState
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.StatRow
import com.wolfberserkr.huginn.core.data.WeighIn
import com.wolfberserkr.huginn.core.data.XpRow
import com.wolfberserkr.huginn.core.ui.DETAIL_WINDOW_DAYS
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime

/**
 * supabase-kt implementation of [HuginnApi]. Reads go straight to the RLS-protected tables; every write goes
 * through the `huginn` edge function (the app never writes tables). The edge function has verify_jwt=false and
 * checks the user's JWT itself, so the Functions plugin sends `Authorization: Bearer <session access token>`
 * plus the `apikey` header.
 *
 * Session handling: every authenticated call first runs [ensureSession], which waits for the persisted session to
 * load (a cold process loads it asynchronously, and until then supabase-kt sends the anon key) and refreshes a token
 * that is about to expire. A server 401/403 gets one session refresh and one retry; if it still fails, [gate] is
 * raised so the app and widget route back to sign-in.
 */
class SupabaseHuginnApi(
    private val gate: AuthGate,
    private val client: SupabaseClient = createClient(),
    private val now: () -> Instant = { Instant.now() },
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : HuginnApi {

    private val refreshLock = Mutex()

    init {
        // Mirror supabase-kt's own sign-outs (no stored session, refresh token revoked, signOut) into the gate;
        // a new sign-in clears it. A routine token refresh (source Refresh) leaves the gate alone.
        scope.launch {
            client.auth.sessionStatus.collect { status ->
                when {
                    status is SessionStatus.NotAuthenticated -> gate.markSignedOut()
                    status is SessionStatus.Authenticated && status.isNew -> gate.markSignedIn()
                }
            }
        }
    }

    override suspend fun signIn(email: String, password: String) {
        client.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
        gate.markSignedIn()
    }

    override suspend fun sessionState(): SessionState {
        if (gate.signedOut.value) return SessionState.SIGNED_OUT
        val status = awaitLoadedStatus() ?: return SessionState.UNKNOWN
        return when (status) {
            is SessionStatus.NotAuthenticated -> SessionState.SIGNED_OUT
            // RefreshFailure: a stored session the network could not refresh. Offline, not signed out.
            is SessionStatus.RefreshFailure, is SessionStatus.Authenticated -> SessionState.SIGNED_IN
            SessionStatus.Initializing -> SessionState.UNKNOWN // not reached: awaitLoadedStatus skips it
        }
    }

    override suspend fun fetchSnapshot(days: Int): Snapshot = authed {
        val dayRows = HuginnJson.decodeFromString(
            ListSerializer(DayRow.serializer()),
            client.from("huginn_days").select {
                order("local_date", Order.DESCENDING)
                limit(days.toLong())
            }.data,
        )
        val statRows = HuginnJson.decodeFromString(
            ListSerializer(StatRow.serializer()),
            client.from("huginn_stats").select().data,
        )
        // Today is the newest row (the server's wake-to-wake day), not the phone's date. fetchedAt is stamped by Repository.
        Snapshot(
            today = dayRows.firstOrNull(),
            stats = statRows,
            history = dayRows,
            fetchedAt = 0L,
            weighIns = weighInsSince(dayRows.lastOrNull()?.localDate),
            xp = xpSince(dayRows.firstOrNull()?.localDate),
            plans = plansAround(dayRows.firstOrNull()?.localDate),
            shifts = upcomingShifts(),
            ride = rideDays(),
            insights = insights(),
        )
    }

    /** The owner's `huginn_insights` row (owner-only by RLS). Null on failure or before the first compute. */
    private suspend fun insights(): InsightsRow? = try {
        val raw = client.from("huginn_insights").select(Columns.list("data", "computed_at")) { limit(1) }.data
        HuginnJson.decodeFromString(ListSerializer(InsightsRow.serializer()), raw).firstOrNull()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("SupabaseHuginnApi", "insights read failed", e)
        null
    }

    /**
     * Jarvis's ride weather (`life_ride_weather`, owner-only by RLS) from yesterday to tomorrow, by the Aruba date.
     * Null on failure (not loaded), which the repository fills from the previous snapshot.
     */
    private suspend fun rideDays(): List<RideRow>? = try {
        val day = LocalDate.now(java.time.ZoneId.of("America/Aruba"))
        val raw = client.from("life_ride_weather").select {
            filter {
                gte("local_date", day.minusDays(1).toString())
                lte("local_date", day.plusDays(1).toString())
            }
            order("local_date", Order.ASCENDING)
        }.data
        HuginnJson.decodeFromString(ListSerializer(RideRow.serializer()), raw)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("SupabaseHuginnApi", "ride weather read failed", e)
        null
    }

    /**
     * Jarvis's day plans (`life_day_plan`, owner-only by RLS) from the day before [today] to three days after, oldest
     * first. All columns are read, so rows decode before and after the server adds `wind_down_at` and `caffeine_by`.
     * A failed read gives null (not loaded), which the repository fills from the previous snapshot.
     */
    private suspend fun plansAround(today: String?): List<PlanRow>? = try {
        val day = today?.let(LocalDate::parse) ?: LocalDate.now(java.time.ZoneId.of("America/Aruba"))
        val raw = client.from("life_day_plan").select {
            filter {
                gte("local_date", day.minusDays(1).toString())
                lte("local_date", day.plusDays(3).toString())
            }
            order("local_date", Order.ASCENDING)
        }.data
        HuginnJson.decodeFromString(ListSerializer(PlanRow.serializer()), raw)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("SupabaseHuginnApi", "day plan read failed", e)
        null
    }

    /** The next confirmed shifts (`life_shifts`, owner-only by RLS) that haven't ended, soonest first; null on failure. */
    private suspend fun upcomingShifts(): List<ShiftRow>? = try {
        val raw = client.from("life_shifts").select(Columns.list("starts_at", "ends_at", "kind")) {
            filter {
                eq("status", "confirmed")
                gt("ends_at", Instant.now().toString())
            }
            order("starts_at", Order.ASCENDING)
            limit(10)
        }.data
        HuginnJson.decodeFromString(ListSerializer(ShiftRow.serializer()), raw)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("SupabaseHuginnApi", "shift read failed", e)
        null
    }

    /**
     * The XP ledger (`huginn_xp`, owner-only by RLS) for the [DETAIL_WINDOW_DAYS] days ending at [today], for the stat
     * detail sheets. A failed read gives null ("not loaded", which the repository fills from the previous snapshot)
     * rather than failing the whole snapshot or claiming no XP. Newest first, so a row cap would drop the oldest.
     */
    private suspend fun xpSince(today: String?): List<XpRow>? {
        if (today == null) return emptyList()
        return try {
            val from = LocalDate.parse(today).minusDays((DETAIL_WINDOW_DAYS - 1).toLong()).toString()
            val raw = client.from("huginn_xp").select(Columns.list("local_date", "stat", "amount", "source", "ref")) {
                filter { gte("local_date", from) }
                order("local_date", Order.DESCENDING)
            }.data
            HuginnJson.decodeFromString(ListSerializer(XpRow.serializer()), raw)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("SupabaseHuginnApi", "xp ledger read failed", e)
            null
        }
    }

    /**
     * The owner's weigh-ins (`viking_docs`, coll `weights`, owner-only by RLS) dated [from] or later, oldest first.
     * Filtered on the doc's own `date`, since a typed weigh-in's doc id need not be its date. A failed or malformed
     * read gives no weigh-ins rather than failing the whole snapshot.
     */
    private suspend fun weighInsSince(from: String?): List<WeighIn> = try {
        // Filtered and ordered on the doc's date server-side, so the read stays small after a history import.
        val rows = client.from("viking_docs").select(Columns.list("data")) {
            filter {
                eq("coll", "weights")
                if (from != null) gte("data->>date", from)
            }
            order("data->>date", Order.ASCENDING)
        }.data
        HuginnJson.parseToJsonElement(rows).jsonArray
            .mapNotNull { row ->
                runCatching { HuginnJson.decodeFromJsonElement(WeighIn.serializer(), row.jsonObject.getValue("data")) }.getOrNull()
            }
            .filter { from == null || it.date >= from }
            .sortedBy { it.date }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("SupabaseHuginnApi", "weigh-in read failed", e)
        emptyList()
    }

    override suspend fun eventsSince(after: String?): List<EventRow> = authed {
        val nowIso = now().toString()
        val raw = client.from("huginn_events").select {
            filter {
                if (after != null) gt("send_after", after)
                lte("send_after", nowIso) // events held for quiet hours must not show early
            }
            order("send_after", Order.ASCENDING)
        }.data
        HuginnJson.decodeFromString(ListSerializer(EventRow.serializer()), raw)
    }

    override suspend fun tick(itemId: String, done: Boolean): DayRow? {
        val res = call(buildJsonObject {
            put("action", "tick")
            put("itemId", itemId)
            put("done", done)
        })
        return if (res is JsonNull) null else HuginnJson.decodeFromJsonElement(DayRow.serializer(), res)
    }

    override suspend fun uploadWeights(weighIns: List<WeighIn>): Int {
        val res = call(buildJsonObject {
            put("action", "weights")
            put("weighIns", HuginnJson.encodeToJsonElement(ListSerializer(WeighIn.serializer()), weighIns))
        })
        return res.jsonObject["added"]?.jsonPrimitive?.int ?: 0
    }

    override suspend fun compute() {
        call(buildJsonObject { put("action", "compute") })
    }

    /** POSTs [body] to the huginn edge function. Throws an exception carrying the server's `{"error": msg}` message. */
    private suspend fun call(body: JsonObject): JsonElement = authed {
        val text = try {
            val response = client.functions.invoke(function = "huginn", builder = {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            })
            val responseText = response.bodyAsText()
            if (!response.status.isSuccess()) throw httpFailure(response.status.value, errorMessage(responseText) ?: "HTTP ${response.status.value}", null)
            responseText
        } catch (e: RestException) {
            throw httpFailure(e.statusCode, errorMessage(e.error) ?: e.error, e)
        }
        if (text.isBlank()) JsonNull else HuginnJson.parseToJsonElement(text)
    }

    /** The session status once it has left `Initializing`, or null if it has not within [SESSION_WAIT_MS]. */
    private suspend fun awaitLoadedStatus(): SessionStatus? =
        withTimeoutOrNull(SESSION_WAIT_MS) { client.auth.sessionStatus.first { it !is SessionStatus.Initializing } }

    /**
     * Runs an authenticated [block] (classified) behind [ensureSession]. A 401/403 gets one refresh and one retry
     * (every huginn action is idempotent, and a rejected call was not applied); an auth failure after that raises
     * [gate].
     */
    private suspend fun <T> authed(block: suspend () -> T): T = try {
        ensureSession()
        try {
            classified(block)
        } catch (e: HuginnAuthException) {
            refreshSession(onlyIfExpiring = false)
            classified(block)
        }
    } catch (e: HuginnAuthException) {
        gate.markSignedOut()
        throw e
    }

    /**
     * Makes sure a call goes out with the user's token, not the anon key: waits for the stored session to load, and
     * refreshes it when it expires within [EXPIRY_MARGIN_S] (a frozen process can sleep through the auto-refresh).
     */
    private suspend fun ensureSession() {
        val status = awaitLoadedStatus() ?: throw HuginnOfflineException("session not ready")
        when (status) {
            is SessionStatus.NotAuthenticated -> throw HuginnAuthException("signed out")
            is SessionStatus.RefreshFailure -> throw HuginnOfflineException("session refresh failed") // supabase-kt retries
            is SessionStatus.Authenticated -> if (expiresSoon(status)) refreshSession(onlyIfExpiring = true)
            SessionStatus.Initializing -> throw HuginnOfflineException("session not ready") // not reached
        }
    }

    @OptIn(ExperimentalTime::class)
    private fun expiresSoon(status: SessionStatus.Authenticated): Boolean =
        status.session.expiresAt.epochSeconds <= now().epochSecond + EXPIRY_MARGIN_S

    /** One refresh at a time, so concurrent callers (worker, widget, screens) never spend the same refresh token twice. */
    private suspend fun refreshSession(onlyIfExpiring: Boolean) = refreshLock.withLock {
        val status = client.auth.sessionStatus.value
        if (onlyIfExpiring && status is SessionStatus.Authenticated && !expiresSoon(status)) return@withLock // done meanwhile
        classified { client.auth.refreshCurrentSession() }
    }

    /** Runs [block], turning every failure into [HuginnAuthException], [HuginnOfflineException] or [HuginnApiException]. */
    private suspend fun <T> classified(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: HuginnApiException) {
        throw e
    } catch (e: HuginnAuthException) {
        throw e
    } catch (e: HuginnOfflineException) {
        throw e
    } catch (e: AuthRestException) {
        throw when {
            e.statusCode == 401 || e.statusCode == 403 || e.error in AUTH_LOST_CODES -> HuginnAuthException(e.message ?: "auth error", e)
            e.statusCode < 500 -> HuginnOfflineException(e.message ?: "auth request failed", e) // 408/429/...: transient, retry next period
            else -> HuginnApiException(e.message ?: "auth server error", e, e.statusCode)
        }
    } catch (e: RestException) {
        throw httpFailure(e.statusCode, e.error, e)
    } catch (e: HttpRequestTimeoutException) {
        throw HuginnOfflineException(e.message ?: "timeout", e)
    } catch (e: HttpRequestException) {
        throw HuginnOfflineException(e.message ?: "network error", e)
    } catch (e: IOException) {
        throw HuginnOfflineException(e.message ?: "network error", e)
    } catch (e: Exception) {
        throw HuginnApiException(e.message ?: e.javaClass.simpleName, e)
    }

    private fun httpFailure(status: Int, message: String, cause: Throwable?): Exception =
        when (status) {
            401, 403 -> HuginnAuthException(message, cause)
            408, 429 -> HuginnOfflineException(message, cause)
            else -> HuginnApiException(message, cause, status)
        }

    private fun errorMessage(raw: String): String? = runCatching {
        HuginnJson.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    companion object {
        /** supabase-kt auth error codes meaning the refresh token is dead or the session is gone: sign in again. */
        private val AUTH_LOST_CODES = setOf("invalid_grant", "refresh_token_not_found", "refresh_token_already_used", "session_not_found")

        /** How long an authenticated call waits for the stored session to load or refresh before reporting offline. */
        private const val SESSION_WAIT_MS = 15_000L

        /** Refresh before a call when the access token expires within this many seconds. */
        private const val EXPIRY_MARGIN_S = 30L

        fun createClient(): SupabaseClient = createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
            // tick, weights and compute replay the whole history on the server; 10 s (the default) can cut off a
            // cold edge function after it has applied the change.
            requestTimeout = 30.seconds
            install(Auth) {
                // Session persisted (SharedPreferences) and auto-refreshed. The default lifecycle callbacks stop the
                // refresh and set the status to Initializing whenever the app is backgrounded, which leaves the
                // worker and widget (no UI, so no ON_START) waiting forever and sending the anon key.
                enableLifecycleCallbacks = false
            }
            install(Postgrest)
            install(Functions)
        }
    }
}
