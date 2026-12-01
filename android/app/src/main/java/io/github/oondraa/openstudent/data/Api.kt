package io.github.oondraa.openstudent.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import io.github.oondraa.openstudent.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.serializer
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** 401 from the Worker: the account is gone (deleted, or signed out elsewhere); the app goes back to the start. */
class Unauthorized(code: String) : Exception(code)

/** Any other failed call; `code` is the Worker's error ("rate_limited", "no_lesson", …) or "HTTP 500". */
class ApiError(val code: String, val status: Int) : Exception(code)

val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

/**
 * The same Worker API as the web app (src/web/api.ts). The account is the Worker's sealed `ost` cookie, kept in
 * app-private storage exactly as a browser keeps it. No e-mail, no password: "Začít" makes an anonymous account,
 * a passkey brings it to another device.
 */
object Api {
    private const val SESSION = "ost"
    private val base = BuildConfig.API_BASE.toHttpUrl()
    private lateinit var prefs: SharedPreferences
    private lateinit var client: OkHttpClient
    private val cookies = mutableListOf<Cookie>()

    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn

    /** Bumped on every sign-in: screens key their state by it, so one account's data never shows to the next. */
    var generation = 0
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
        prefs.getStringSet("cookies", emptySet())!!.mapNotNullTo(cookies) { Cookie.parse(base, it) }
        client = OkHttpClient.Builder()
            .cookieJar(Jar)
            // "Android" in it: the passkey list in Settings names the device by its user agent.
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("user-agent", "OpenStudent/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE}; ${Build.MODEL})").build())
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .build()
        _signedIn.value = hasSession()
    }

    private fun hasSession() = synchronized(cookies) { cookies.any { it.name == SESSION && it.expiresAt > System.currentTimeMillis() } }

    private object Jar : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(Api.cookies) {
                for (c in cookies) {
                    Api.cookies.removeAll { it.name == c.name && it.path == c.path && it.domain == c.domain }
                    if (c.expiresAt > System.currentTimeMillis()) Api.cookies += c
                }
                prefs.edit().putStringSet("cookies", Api.cookies.map { it.toString() }.toSet()).apply()
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            return synchronized(cookies) { cookies.filter { it.expiresAt > now && it.matches(url) } }
        }
    }

    /** The response body as text; errors become Unauthorized / ApiError. */
    private suspend fun raw(path: String, body: String? = null): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${BuildConfig.API_BASE}/api$path")
            .apply { if (body != null) post(body.toRequestBody("application/json".toMediaType())) }
            .build()
        client.newCall(request).execute().use { res ->
            val text = res.body?.string().orEmpty()
            val err = runCatching { json.decodeFromString<ErrorBody>(text) }.getOrNull()
            if (res.code == 401) {
                signedOut()
                throw Unauthorized(err?.error ?: "unauthenticated")
            }
            if (!res.isSuccessful) throw ApiError(err?.message ?: err?.error ?: "HTTP ${res.code}", res.code)
            text
        }
    }

    private suspend fun <T> call(path: String, ser: KSerializer<T>, body: String? = null): T = json.decodeFromString(ser, raw(path, body))

    private suspend inline fun <reified T> get(path: String): T = call(path, serializer())

    private suspend fun post(path: String, body: JsonObject = JsonObject(emptyMap())) {
        raw(path, body.toString())
    }

    private fun startedSession() {
        generation++
        _signedIn.value = hasSession()
    }

    // ---------- account ----------

    /** "Začít": a new anonymous account on this phone. */
    suspend fun startAnonymous() {
        raw("/auth/anon", "{}")
        startedSession()
    }

    /** Passkey sign-in, step 1: WebAuthn request options as JSON, handed to the Credential Manager as they are. */
    suspend fun passkeyLoginOptions(): String = raw("/auth/passkey/options", "{}")

    /** Step 2: the Credential Manager's signed response → this phone gets the passkey's account. */
    suspend fun passkeyLogin(responseJson: String) {
        raw("/auth/passkey/verify", responseJson)
        startedSession()
    }

    suspend fun passkeyAddOptions(): String = raw("/me/passkey/options", "{}")
    suspend fun passkeyAdd(responseJson: String) = raw("/me/passkey", responseJson)
    suspend fun passkeyDelete(id: String) = post("/me/passkey/${enc(id)}/delete")

    /** Signing out. An account without a passkey is deleted by the server right away (the app warns first). */
    suspend fun logout() {
        runCatching { post("/logout") }
        signedOut()
    }

    suspend fun deleteAccount() {
        post("/me/delete")
        signedOut()
    }

    /** Forgets the session and everything cached for it. */
    fun signedOut() {
        synchronized(cookies) {
            cookies.clear()
            prefs.edit().remove("cookies").apply()
        }
        Cache.clear()
        _signedIn.value = false
    }

    suspend fun me(): Me = get("/me")

    /** School, class, groups, nickname, where they eat: only the fields given change. */
    suspend fun setProfile(school: String? = null, cls: String? = null, groups: List<String>? = null, lunch: String? = null) = post(
        "/me/profile",
        buildJsonObject {
            school?.let { put("school", it) }
            cls?.let { put("cls", it) }
            groups?.let { put("groups", JsonArray(it.map(::JsonPrimitive))) }
            lunch?.let { put("lunch", it) }
        },
    )

    suspend fun schools(): SchoolsResponse = get("/schools")
    suspend fun classGroups(school: String, cls: String): GroupsResponse = get("/schools/${enc(school)}/groups?class=${enc(cls)}")

    // ---------- timetables ----------

    suspend fun timetable(monday: String): TimetableResponse = get("/timetable?week=$monday")

    /** Permanent timetable (no substitutions) of the week starting `monday`: the school's regular pattern. */
    suspend fun permanentTimetable(monday: String): TimetableResponse = get("/timetable?week=$monday&static=1")

    /** The whole school's week (free rooms, teachers). */
    suspend fun schoolWeek(monday: String): SchoolWeekResponse = get("/school/week?week=$monday")

    /** When every class in the city finishes on `date` (Kdo kdy končí). */
    suspend fun ends(date: String): EndsResponse = get("/ends?date=$date")

    // ---------- tests ----------

    suspend fun tests(monday: String): TestsResponse = get("/tests?week=$monday")
    suspend fun upcomingTests(): TestsResponse = get("/tests/upcoming")

    suspend fun addTest(date: String, l: Lesson, kind: String, note: String): TestsResponse = call(
        "/tests", serializer(),
        buildJsonObject {
            put("date", date)
            put("start", l.start)
            put("subject", l.subject)
            put("group", l.group)
            put("kind", kind)
            put("note", note)
        }.toString(),
    )

    suspend fun deleteTest(id: Long): TestsResponse = call("/tests/$id/delete", serializer(), "{}")
    suspend fun flagTest(id: Long, on: Boolean): TestsResponse = call("/tests/$id/flag", serializer(), buildJsonObject { put("on", on) }.toString())

    // ---------- canteen ----------

    suspend fun lunch(): LunchResponse = get("/lunch")
    suspend fun canteen(): CanteenResponse = get("/canteen")

    /** Queue forecast of the student's canteen (from timetables, not a live count). */
    suspend fun canteenCrowd(): Crowd = get("/canteen/crowd")

    /** Orders `veta` for the day (switching from the ordered meal), or cancels the day with null. Real money. */
    suspend fun order(date: String, veta: String?): CanteenResponse =
        call("/canteen/order", serializer(), buildJsonObject { put("date", date); put("veta", veta) }.toString())

    suspend fun stravaConnect(jmeno: String, heslo: String) = post("/strava", buildJsonObject { put("jmeno", jmeno); put("heslo", heslo) })
    suspend fun stravaDisconnect() = post("/strava/disconnect")

    /** Bug report or idea, sent to the developer's Telegram. */
    suspend fun report(kind: String, text: String, meta: Map<String, String>) = post(
        "/report",
        buildJsonObject {
            put("kind", kind)
            put("text", text)
            put("meta", buildJsonObject { meta.forEach { (k, v) -> put(k, v) } })
        },
    )

    @Serializable
    private class Ok
}
