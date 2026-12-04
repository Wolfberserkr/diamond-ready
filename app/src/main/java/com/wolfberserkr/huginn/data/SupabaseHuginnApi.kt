package com.wolfberserkr.huginn.data

import com.wolfberserkr.huginn.BuildConfig
import com.wolfberserkr.huginn.core.data.DayRow
import com.wolfberserkr.huginn.core.data.EventRow
import com.wolfberserkr.huginn.core.data.HuginnApi
import com.wolfberserkr.huginn.core.data.HuginnJson
import com.wolfberserkr.huginn.core.data.Snapshot
import com.wolfberserkr.huginn.core.data.StatRow
import com.wolfberserkr.huginn.core.data.WeighIn
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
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

    override suspend fun fetchSnapshot(days: Int): Snapshot {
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
        return Snapshot(today = dayRows.firstOrNull(), stats = statRows, history = dayRows, fetchedAt = 0L)
    }

    override suspend fun eventsSince(createdAfter: String?): List<EventRow> {
        val nowIso = now().toString()
        val raw = client.from("huginn_events").select {
            filter {
                if (createdAfter != null) gt("created_at", createdAfter)
                lte("send_after", nowIso) // events held for quiet hours must not show early
            }
            order("created_at", Order.ASCENDING)
        }.data
        return HuginnJson.decodeFromString(ListSerializer(EventRow.serializer()), raw)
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
    private suspend fun call(body: JsonObject): JsonElement {
        val text = try {
            val response = client.functions.invoke(function = "huginn", builder = {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            })
            val responseText = response.bodyAsText()
            if (!response.status.isSuccess()) throw HuginnApiException(errorMessage(responseText) ?: "HTTP ${response.status.value}")
            responseText
        } catch (e: RestException) {
            throw HuginnApiException(errorMessage(e.error) ?: e.error, e)
        }
        return if (text.isBlank()) JsonNull else HuginnJson.parseToJsonElement(text)
    }

    private fun errorMessage(raw: String): String? = runCatching {
        HuginnJson.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    companion object {
        fun createClient(): SupabaseClient = createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
            install(Auth) // session persisted (SharedPreferences) and auto-refreshed by default
            install(Postgrest)
            install(Functions)
        }
    }
}

class HuginnApiException(message: String, cause: Throwable? = null) : Exception(message, cause)
