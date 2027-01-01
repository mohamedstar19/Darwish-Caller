package com.darwishtech.caller

import java.io.IOException
import java.time.Instant
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class Me(
    val phone: String,
    val country: String,
    val name: String?,
    val showNameOnCall: Boolean,
    val searchable: Boolean,
    val shareNames: Boolean,
    /** Whether the photo, job and company show next to the name when calling. */
    val callCard: Boolean = false,
    /** Whether others see that I opened their number, and I see who opened mine. */
    val showViews: Boolean = false,
    /** People waiting for me to say who I am. */
    val waitingRequests: Int = 0,
)

/** What a caller chose to show next to their name. [photo] is a JPEG. */
class CallCard(val job: String?, val company: String?, val photo: ByteArray?)

enum class Kind { PERSON, BUSINESS, SCAM, UNKNOWN }

enum class Complaint(val key: String, val label: String, val warning: String) {
    SCAM("scam", "نصب", "ناس بلغت إنه نصاب"),
    SPAM("spam", "إزعاج", "مكالمات مزعجة ومتكررة"),
    ADS("ads", "إعلانات", "مكالمات إعلانات"),
    THREAT("threat", "تهديد", "ناس بلغت إنه بيهدد"),
    IMPERSONATION("impersonation", "انتحال صفة", "بينتحل صفة حد أو جهة");

    companion object {
        fun of(key: String?) = entries.find { it.key == key }
    }
}

data class Caller(
    val kind: Kind,
    val name: String? = null,
    val reason: String? = null,
    val complaint: Complaint? = null,
    val reporters: Int = 0,
    val card: CallCard? = null,
) {
    val title: String
        get() = when (kind) {
            Kind.PERSON, Kind.BUSINESS -> name.orEmpty()
            Kind.UNKNOWN -> "رقم مش معروف"
            Kind.SCAM -> if (complaint == null || complaint == Complaint.SCAM || complaint == Complaint.IMPERSONATION) "احتمال نصب" else "رقم عليه بلاغات"
        }
}

data class NameGroup(val name: String, val count: Int)
data class MyNames(val total: Int, val names: List<NameGroup>)
data class PhoneName(val phone: String, val name: String)
data class ProfileView(val name: String, val time: Long)
data class NameRequest(val id: String, val name: String, val phone: String, val accepted: Boolean)

/** [status] is 0 when the server could not be reached. The message is ready to show. */
class ApiException(val status: Int, message: String) : Exception(message)

interface Api {
    /** Returns the code itself only while the server is in test mode. */
    suspend fun sendCode(phone: String, country: String): String?
    /** Returns the session token. */
    suspend fun verify(phone: String, country: String, code: String): String
    suspend fun me(): Me
    suspend fun update(name: String? = null, showNameOnCall: Boolean? = null, searchable: Boolean? = null): Me
    suspend fun callCard(): CallCard?
    /** Null turns it off and removes it from the server. */
    suspend fun setCallCard(card: CallCard?)
    suspend fun setSharing(enabled: Boolean, consentVersion: String)
    suspend fun uploadNames(contacts: List<PhoneName>)
    suspend fun myNames(): MyNames
    suspend fun lookup(phone: String, duringCall: Boolean): Caller
    suspend fun sendCallReason(phone: String, reason: String)
    suspend fun report(phone: String, complaint: Complaint)
    suspend fun withdrawReport(phone: String)
    suspend fun setShowViews(enabled: Boolean, consentVersion: String)
    suspend fun views(): List<ProfileView>
    /** Succeeds the same way whether or not the number has the app. */
    suspend fun requestName(phone: String)
    suspend fun requests(): List<NameRequest>
    suspend fun answerRequest(id: String, accept: Boolean)
    suspend fun export(): String
    suspend fun logout()
    suspend fun deleteAccount()
}

class HttpApi(baseUrl: String, private val token: () -> String?) : Api {
    private val base = baseUrl.trimEnd('/').toHttpUrl()

    // The caller card is only useful while the phone rings, so a slow answer counts as no answer.
    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).connectTimeout(5, TimeUnit.SECONDS).build()
    private val callClient = client.newBuilder().callTimeout(6, TimeUnit.SECONDS).build()

    private suspend fun send(
        method: String,
        path: List<String>,
        body: JSONObject? = null,
        query: Map<String, String> = emptyMap(),
        http: OkHttpClient = client,
    ): String = withContext(Dispatchers.IO) {
        val url = base.newBuilder().addPathSegment("v1").apply {
            path.forEach(::addPathSegment)
            query.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        val payload = body?.toString()?.toRequestBody(JSON)
            ?: if (method == "POST" || method == "PUT") ByteArray(0).toRequestBody() else null
        val request = Request.Builder().url(url).method(method, payload).apply {
            token()?.let { header("Authorization", "Bearer $it") }
        }.build()
        val (code, text) = try {
            http.newCall(request).execute().use { it.code to it.body.string() }
        } catch (_: IOException) {
            throw ApiException(0, "مش عارفين نوصل للسيرفر. اتأكد من النت وجرّب تاني.")
        }
        if (code !in 200..299) {
            val message = try { JSONObject(text).getString("message") } catch (_: JSONException) { "حصلت مشكلة. جرّب تاني." }
            throw ApiException(code, message)
        }
        text
    }

    private fun phoneBody(phone: String, country: String) = JSONObject().put("phone", phone).put("country", country)

    private fun parseMe(text: String) = JSONObject(text).let {
        Me(
            phone = it.getString("phone"),
            country = it.getString("country"),
            name = it.text("displayName"),
            showNameOnCall = it.getBoolean("showNameOnCall"),
            searchable = it.getBoolean("searchable"),
            shareNames = it.getBoolean("shareNames"),
            callCard = it.getBoolean("callCard"),
            showViews = it.optBoolean("showViews"),
            waitingRequests = it.optInt("waitingRequests"),
        )
    }

    private fun parseCard(json: JSONObject?) = json?.let {
        CallCard(it.text("job"), it.text("company"), it.text("photo")?.let { photo -> Base64.getDecoder().decode(photo) })
    }

    override suspend fun sendCode(phone: String, country: String) =
        JSONObject(send("POST", listOf("auth", "start"), phoneBody(phone, country))).text("devCode")

    override suspend fun verify(phone: String, country: String, code: String): String =
        JSONObject(send("POST", listOf("auth", "verify"), phoneBody(phone, country).put("code", code))).getString("token")

    override suspend fun me() = parseMe(send("GET", listOf("me")))

    override suspend fun update(name: String?, showNameOnCall: Boolean?, searchable: Boolean?) = parseMe(
        send("PATCH", listOf("me"), JSONObject().putOpt("displayName", name).putOpt("showNameOnCall", showNameOnCall).putOpt("searchable", searchable)),
    )

    override suspend fun callCard() = parseCard(JSONObject(send("GET", listOf("me", "call-card"))).optJSONObject("card"))

    override suspend fun setCallCard(card: CallCard?) {
        val path = listOf("me", "call-card")
        if (card == null) send("DELETE", path)
        else send("PUT", path, JSONObject().putOpt("job", card.job).putOpt("company", card.company).putOpt("photo", card.photo?.let(Base64.getEncoder()::encodeToString)))
    }

    override suspend fun setSharing(enabled: Boolean, consentVersion: String) {
        send("PUT", listOf("sharing"), JSONObject().put("enabled", enabled).put("consentVersion", consentVersion))
    }

    override suspend fun uploadNames(contacts: List<PhoneName>) {
        val list = JSONArray(contacts.map { JSONObject().put("phone", it.phone).put("name", it.name) })
        send("PUT", listOf("names"), JSONObject().put("contacts", list))
    }

    override suspend fun myNames(): MyNames {
        val json = JSONObject(send("GET", listOf("names", "mine")))
        val names = json.getJSONArray("names")
        return MyNames(json.getInt("total"), List(names.length()) { i -> names.getJSONObject(i).let { NameGroup(it.getString("name"), it.getInt("count")) } })
    }

    override suspend fun lookup(phone: String, duringCall: Boolean): Caller {
        val query = mapOf("phone" to phone, "context" to if (duringCall) "call" else "search")
        val json = JSONObject(send("GET", listOf("lookup"), query = query, http = if (duringCall) callClient else client))
        val scam = json.optJSONObject("scam")
        return Caller(
            kind = Kind.entries.find { it.name.equals(json.getString("kind"), ignoreCase = true) } ?: Kind.UNKNOWN,
            name = json.text("name"),
            reason = json.text("reason"),
            complaint = Complaint.of(scam?.text("top")),
            reporters = scam?.optInt("reporters") ?: 0,
            card = parseCard(json.optJSONObject("card")),
        )
    }

    override suspend fun sendCallReason(phone: String, reason: String) {
        send("POST", listOf("calls", "reason"), JSONObject().put("phone", phone).put("reason", reason))
    }

    override suspend fun report(phone: String, complaint: Complaint) {
        send("POST", listOf("reports"), JSONObject().put("phone", phone).put("reason", complaint.key))
    }

    override suspend fun withdrawReport(phone: String) {
        send("DELETE", listOf("reports", phone))
    }

    override suspend fun setShowViews(enabled: Boolean, consentVersion: String) {
        send("PUT", listOf("me", "views"), JSONObject().put("enabled", enabled).put("consentVersion", consentVersion))
    }

    override suspend fun views(): List<ProfileView> {
        val list = JSONObject(send("GET", listOf("me", "views"))).getJSONArray("views")
        return List(list.length()) { i -> list.getJSONObject(i).let { ProfileView(it.getString("name"), Instant.parse(it.getString("viewedAt")).toEpochMilli()) } }
    }

    override suspend fun requestName(phone: String) {
        send("POST", listOf("requests"), JSONObject().put("phone", phone))
    }

    override suspend fun requests(): List<NameRequest> {
        val list = JSONObject(send("GET", listOf("requests"))).getJSONArray("requests")
        return List(list.length()) { i -> list.getJSONObject(i).let { NameRequest(it.getString("id"), it.getString("name"), it.getString("phone"), it.getBoolean("accepted")) } }
    }

    override suspend fun answerRequest(id: String, accept: Boolean) {
        send("PUT", listOf("requests", id), JSONObject().put("accept", accept))
    }

    override suspend fun export() = send("GET", listOf("me", "export"))

    override suspend fun logout() {
        send("POST", listOf("auth", "logout"))
    }

    override suspend fun deleteAccount() {
        send("DELETE", listOf("me"))
    }

    private companion object {
        val JSON = "application/json".toMediaType()

        /** `optString` turns a JSON null into the text "null", so nulls are checked first. */
        fun JSONObject.text(key: String): String? = if (isNull(key)) null else getString(key)
    }
}
