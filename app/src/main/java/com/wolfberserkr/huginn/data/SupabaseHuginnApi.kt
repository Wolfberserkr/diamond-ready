package com.wolfberserkr.huginn.data

import com.wolfberserkr.huginn.BuildConfig
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.HuginnApiException
import com.wolfberserkr.huginn.core.data.HuginnAuthException
import com.wolfberserkr.huginn.core.data.HuginnOfflineException
import com.wolfberserkr.huginn.core.data.HuginnJson
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.StatRow
import com.wolfberserkr.huginn.core.data.WeighIn
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.time.Instant

/**
 * supabase-kt implementation of [HuginnApi]. Reads go straight to the RLS-protected tables; every write goes
 * through the `huginn` edge function (the app never writes tables). The edge function has verify_jwt=false and
 * checks the user's JWT itself, so the Functions plugin sends `Authorization: Bearer <session access token>`
 * plus the `apikey` header.
 */
class SupabaseHuginnApi(
    private val client: SupabaseClient = createClient(),
    private val now: () -> Instant = { Instant.now() },
) : HuginnApi {

    override suspend fun signIn(email: String, password: String) {
        client.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    override suspend fun isSignedIn(): Boolean {
        client.auth.awaitInitialization()
        return client.auth.currentSessionOrNull() != null
    }

    override suspend fun fetchSnapshot(days: Int): Snapshot = classified {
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
        Snapshot(today = dayRows.firstOrNull(), stats = statRows, history = dayRows, fetchedAt = 0L)
    }

    override suspend fun eventsSince(after: String?): List<EventRow> = classified {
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
    private suspend fun call(body: JsonObject): JsonElement = classified {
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

        fun createClient(): SupabaseClient = createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
            install(Auth) // session persisted (SharedPreferences) and auto-refreshed by default
            install(Postgrest)
            install(Functions)
        }
    }
}
