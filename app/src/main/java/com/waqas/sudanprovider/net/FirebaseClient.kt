package com.waqas.sudanprovider.net

import com.waqas.sudanprovider.data.Member
import com.waqas.sudanprovider.data.MemberLogic
import com.waqas.sudanprovider.data.MemberStatus
import com.waqas.sudanprovider.data.Order
import com.waqas.sudanprovider.data.OrderStatus
import com.waqas.sudanprovider.data.Profile
import com.waqas.sudanprovider.data.Provider
import com.waqas.sudanprovider.data.ProviderProduct
import com.waqas.sudanprovider.data.ServerSettings
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** خطأ اتصال برسالة عربية بسيطة جاهزة للعرض على المقدم. */
class FirebaseException(message: String) : Exception(message)

/**
 * عميل الخادم الخاص المدمج داخليًا في التطبيق، عبر واجهات REST
 * الرسمية فقط ودون أي SDK خارجي. إعدادات الخادم ثوابت داخلية
 * (FirebaseConfig) لا تظهر للمقدم ولا تُعدَّل من الواجهة.
 *
 * كل الدوال حاجبة (blocking) ويجب استدعاؤها من خيط خلفي.
 */
class FirebaseClient(private val settings: ServerSettings) {

    // ---------- المصادقة ----------

    /** إنشاء حساب جديد بالبريد وكلمة المرور. يحدّث الإعدادات بالجلسة. */
    fun signUp(email: String, password: String) {
        authRequest("signUp", email, password)
    }

    /** تسجيل الدخول بالبريد وكلمة المرور. يحدّث الإعدادات بالجلسة. */
    fun signIn(email: String, password: String) {
        authRequest("signInWithPassword", email, password)
    }

    fun signOut() {
        settings.uid = ""
        settings.idToken = ""
        settings.refreshToken = ""
        settings.tokenExpiresAt = 0L
        settings.memberStatus = MemberStatus.UNKNOWN
    }

    private fun authRequest(action: String, email: String, password: String) {
        requireConfigured()
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:$action" +
            "?key=${enc(FirebaseConfig.WEB_API_KEY)}"
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("returnSecureToken", true)
        val response = postJson(url, body, null)
        settings.email = email.trim()
        settings.uid = response.optString("localId")
        settings.idToken = response.optString("idToken")
        settings.refreshToken = response.optString("refreshToken")
        val expiresIn = response.optString("expiresIn").toLongOrNull() ?: 3600L
        settings.tokenExpiresAt = System.currentTimeMillis() + expiresIn * 1000L
        if (settings.uid.isBlank() || settings.idToken.isBlank()) {
            throw FirebaseException("تعذر إتمام تسجيل الدخول، حاول مرة أخرى.")
        }
    }

    /** يجدد رمز الدخول إن انتهت صلاحيته قبل أي عملية Firestore. */
    private fun ensureFreshToken() {
        requireConfigured()
        if (settings.uid.isBlank() || settings.refreshToken.isBlank()) {
            throw FirebaseException("سجّل الدخول أولًا من شاشة حسابي.")
        }
        if (System.currentTimeMillis() < settings.tokenExpiresAt - 60_000L) return
        val url = "https://securetoken.googleapis.com/v1/token?key=${enc(FirebaseConfig.WEB_API_KEY)}"
        val body = JSONObject()
            .put("grant_type", "refresh_token")
            .put("refresh_token", settings.refreshToken)
        val response = postJson(url, body, null)
        settings.idToken = response.optString("id_token")
        settings.refreshToken = response.optString("refresh_token", settings.refreshToken)
        val expiresIn = response.optString("expires_in").toLongOrNull() ?: 3600L
        settings.tokenExpiresAt = System.currentTimeMillis() + expiresIn * 1000L
        if (settings.idToken.isBlank()) {
            throw FirebaseException("انتهت الجلسة، سجّل الدخول من جديد.")
        }
    }

    // ---------- بيانات خدمتي وأصنافي ----------

    /** يقرأ مستند خدمتي providers/{uid}؛ null إن لم أُسجّل خدمتي بعد. */
    fun fetchMyProvider(): Provider? {
        ensureFreshToken()
        val fields = getDocumentFields("providers", settings.uid) ?: return null
        return FirestoreJson.providerFromFields(fields, settings.uid)
    }

    /**
     * يحفظ بيانات خدمتي في providers/{uid}: إنشاء عند أول مرة
     * وتحديث كامل بعدها، فتظهر للعميل بالتفاصيل المدخلة نفسها.
     */
    fun saveMyProvider(provider: Provider, isNew: Boolean) {
        ensureFreshToken()
        val fields = FirestoreJson.providerToFields(provider)
        if (isNew) {
            createDocumentWithId("providers", settings.uid, fields)
        } else {
            patchDocument("providers", settings.uid, fields)
        }
    }

    /** يجلب أصنافي وحدها من products حيث providerId هو معرّفي. */
    fun fetchMyProducts(): List<ProviderProduct> {
        ensureFreshToken()
        return runQuery(
            FirestoreJson.equalityQueryBody("products", "providerId", settings.uid, limit = 500)
        ).map { (id, fields) ->
            FirestoreJson.productFromFields(fields, id)
        }.sortedWith(compareBy({ it.category }, { it.name }))
    }

    /** يضيف صنفًا جديدًا ويعيد معرّف مستنده. */
    fun createProduct(product: ProviderProduct): String {
        ensureFreshToken()
        return createDocument("products", FirestoreJson.productToFields(product))
    }

    /** يحدّث صنفًا من أصنافي بحقوله كاملة. */
    fun updateProduct(product: ProviderProduct) {
        ensureFreshToken()
        patchDocument("products", product.id, FirestoreJson.productToFields(product))
    }

    /** يحذف صنفًا من أصنافي نهائيًا. */
    fun deleteProduct(productId: String) {
        ensureFreshToken()
        deleteDocument("products", productId)
    }

    // ---------- الطلبات الواردة ----------

    /** يجلب الطلبات الواردة إليّ حيث providerId هو معرّفي، الأحدث أولًا. */
    fun fetchIncomingOrders(): List<Order> {
        ensureFreshToken()
        return runQuery(
            FirestoreJson.equalityQueryBody("orders", "providerId", settings.uid, limit = 200)
        ).map { (id, fields) ->
            FirestoreJson.orderFromFields(fields, id)
        }.sortedByDescending { it.createdAt }
    }

    /** يجلب طلبًا واحدًا بكل حقوله لتحديث شاشته. */
    fun fetchOrder(serverId: String): Order {
        ensureFreshToken()
        val fields = getDocumentFields("orders", serverId)
            ?: throw FirebaseException("تعذر إتمام العملية، حاول لاحقًا.")
        return FirestoreJson.orderFromFields(fields, serverId)
    }

    /**
     * ينقل طلبًا واردًا إلى حالته التالية أو يلغيه قبل الجاهزية،
     * بكتابة حقول الحالة وطوابعها فقط كما تسمح قواعد الأمان.
     */
    fun updateOrderStatus(serverId: String, status: OrderStatus, cancelReason: String = "") {
        ensureFreshToken()
        patchDocument(
            "orders", serverId,
            FirestoreJson.providerOrderPatch(status, System.currentTimeMillis(), cancelReason)
        )
    }

    /**
     * يكتب رقعة انتقال بروتوكول خدمة واحدة (عرض اتفاق، رحلة
     * جاهزة، تأكيد توفر وسعر، عرض استبدال، بدء تحضير) بحقولها
     * وحدها كما بنتها FirestoreJson وتسمح قواعد الأمان.
     */
    fun updateOrderProtocol(serverId: String, patch: Map<String, Any?>) {
        ensureFreshToken()
        patchDocument("orders", serverId, patch)
    }

    // ---------- مستند العضو ----------

    /**
     * يزامن مستند العضو users/{uid} عند إنشاء الحساب وأول دخول
     * وكل دخول وبدء التطبيق:
     * - إن وُجد المستند: يحدّث بيانات المقدم وlastLoginAt فقط،
     *   ويعيد العضو بحالته كما حددتها الإدارة (active/frozen).
     * - إن غاب ولم يكن مسجلًا من قبل: ينشئه active/member.
     * - إن غاب وكان مسجلًا من قبل: حذفه الأدمن؛ يعيد null
     *   ولا يعيد إنشاءه.
     */
    fun syncMember(profile: Profile, wasRegisteredBefore: Boolean): Member? {
        ensureFreshToken()
        val now = System.currentTimeMillis()
        val existing = fetchMember()
        if (existing != null) {
            patchDocument(
                "users", settings.uid,
                FirestoreJson.memberProfilePatch(
                    profile.name, profile.phone, profile.area, now
                )
            )
            settings.memberStatus = existing.status
            return existing.copy(
                name = profile.name.ifBlank { existing.name },
                phone = profile.phone.ifBlank { existing.phone },
                district = profile.area.ifBlank { existing.district },
                // المزامنة من تطبيق مقدم الخدمة تثبّت نوع الحساب
                // provider دون مساس بالحالة أو الدور.
                accountType = Member.ACCOUNT_PROVIDER,
                lastLoginAt = now
            )
        }
        if (!MemberLogic.shouldCreateMemberDoc(
                docExists = false, wasRegisteredBefore = wasRegisteredBefore
            )
        ) {
            return null
        }
        val member = Member(
            uid = settings.uid,
            email = settings.email,
            name = profile.name,
            phone = profile.phone,
            district = profile.area,
            status = MemberStatus.ACTIVE,
            role = Member.ROLE_MEMBER,
            accountType = Member.ACCOUNT_PROVIDER,
            createdAt = now,
            lastLoginAt = now
        )
        createDocumentWithId("users", settings.uid, FirestoreJson.memberToFields(member))
        settings.memberStatus = MemberStatus.ACTIVE
        return member
    }

    /** يقرأ مستند العضو؛ null إن لم يوجد (لم يُنشأ أو حذفه الأدمن). */
    fun fetchMember(): Member? {
        ensureFreshToken()
        val url = "${documentsBase()}/users/${enc(settings.uid)}"
        val (code, text) = requestRawWithStatus("GET", url, null, settings.idToken)
        if (code == 404) return null
        if (code !in 200..299) throw FirebaseException(arabicError(code, text))
        val document = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw FirebaseException("تعذر إتمام العملية، حاول لاحقًا.")
        }
        val fields = FirestoreJson.decodeFields(
            document.optJSONObject("fields") ?: JSONObject()
        )
        val member = FirestoreJson.memberFromFields(fields, settings.uid)
        settings.memberStatus = member.status
        return member
    }

    /** يحدّث بيانات العضو الشخصية فقط، دون مساس بالحالة أو الدور. */
    fun updateMemberProfile(profile: Profile) {
        ensureFreshToken()
        patchDocument(
            "users", settings.uid,
            FirestoreJson.memberProfilePatch(
                profile.name, profile.phone, profile.area,
                System.currentTimeMillis()
            )
        )
    }

    // ---------- Firestore REST ----------

    private fun documentsBase(): String =
        "https://firestore.googleapis.com/v1/projects/${enc(FirebaseConfig.PROJECT_ID)}" +
            "/databases/(default)/documents"

    private fun createDocument(collection: String, fields: Map<String, Any?>): String {
        val url = "${documentsBase()}/$collection"
        val response = postJson(url, FirestoreJson.documentBody(fields), settings.idToken)
        val name = response.optString("name")
        return name.substringAfterLast('/', name)
    }

    private fun createDocumentWithId(
        collection: String,
        documentId: String,
        fields: Map<String, Any?>
    ) {
        val url = "${documentsBase()}/$collection?documentId=${enc(documentId)}"
        postJson(url, FirestoreJson.documentBody(fields), settings.idToken)
    }

    private fun patchDocument(collection: String, documentId: String, fields: Map<String, Any?>) {
        val masks = fields.keys.joinToString("&") { "updateMask.fieldPaths=${enc(it)}" }
        val url = "${documentsBase()}/$collection/${enc(documentId)}?$masks"
        requestJson("PATCH", url, FirestoreJson.documentBody(fields), settings.idToken)
    }

    /** يقرأ مستندًا واحدًا؛ null إن لم يوجد. */
    private fun getDocumentFields(
        collection: String,
        documentId: String
    ): Map<String, Any?>? {
        val url = "${documentsBase()}/$collection/${enc(documentId)}"
        // GET بلا جسم: كتابة جسم مع GET تقلبه POST في HttpURLConnection.
        val (code, text) = requestRawWithStatus("GET", url, null, settings.idToken)
        if (code == 404) return null
        if (code !in 200..299) throw FirebaseException(arabicError(code, text))
        val document = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw FirebaseException("تعذر إتمام العملية، حاول لاحقًا.")
        }
        return FirestoreJson.decodeFields(
            document.optJSONObject("fields") ?: JSONObject()
        )
    }

    private fun deleteDocument(collection: String, documentId: String) {
        val url = "${documentsBase()}/$collection/${enc(documentId)}"
        requestRaw("DELETE", url, "", settings.idToken)
    }

    private fun runQuery(body: JSONObject): List<Pair<String, Map<String, Any?>>> {
        val url = "${documentsBase()}:runQuery"
        val raw = requestRaw("POST", url, body.toString(), settings.idToken)
        val result = mutableListOf<Pair<String, Map<String, Any?>>>()
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val document = entry.optJSONObject("document") ?: continue
                val name = document.optString("name")
                val id = name.substringAfterLast('/', name)
                val fieldsJson = document.optJSONObject("fields") ?: JSONObject()
                result.add(id to FirestoreJson.decodeFields(fieldsJson))
            }
        } catch (e: Exception) {
            if (e is FirebaseException) throw e
            throw FirebaseException("تعذر إتمام العملية، حاول لاحقًا.")
        }
        return result
    }

    // ---------- HTTP ----------

    private fun requireConfigured() {
        // الثوابت مدمجة فعليًا؛ غيابها داخليًا يعني العمل محليًا بصمت.
        if (!FirebaseConfig.isEmbedded) {
            throw FirebaseException("تعذر إتمام العملية الآن، حاول بعد قليل.")
        }
    }

    private fun enc(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun postJson(url: String, body: JSONObject, bearer: String?): JSONObject {
        val raw = requestRaw("POST", url, body.toString(), bearer)
        return try {
            JSONObject(raw)
        } catch (e: Exception) {
            throw FirebaseException("تعذر إتمام العملية، حاول لاحقًا.")
        }
    }

    private fun requestJson(method: String, url: String, body: JSONObject, bearer: String?): JSONObject {
        val raw = requestRaw(method, url, body.toString(), bearer)
        if (raw.isBlank()) return JSONObject()
        return try {
            JSONObject(raw)
        } catch (e: Exception) {
            JSONObject()
        }
    }

    private fun requestRaw(method: String, url: String, body: String, bearer: String?): String {
        val (code, text) = requestRawWithStatus(method, url, body, bearer)
        if (code !in 200..299) {
            throw FirebaseException(arabicError(code, text))
        }
        return text
    }

    private fun requestRawWithStatus(
        method: String,
        url: String,
        body: String?,
        bearer: String?
    ): Pair<Int, String> {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                if (!bearer.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearer")
                }
                if (!body.isNullOrEmpty()) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (!body.isNullOrEmpty()) {
                OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(body)
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = if (stream == null) "" else BufferedReader(
                InputStreamReader(stream, StandardCharsets.UTF_8)
            ).use { it.readText() }
            return code to text
        } catch (e: java.net.UnknownHostException) {
            throw FirebaseException("لا يوجد اتصال بالإنترنت، تحقق من الشبكة وحاول مجددًا.")
        } catch (e: java.net.SocketTimeoutException) {
            throw FirebaseException("الشبكة بطيئة وانتهت مهلة الاتصال، حاول مجددًا.")
        } catch (e: Exception) {
            throw FirebaseException("تعذر الاتصال الآن، حاول بعد قليل.")
        } finally {
            connection?.disconnect()
        }
    }

    /** يحوّل الأخطاء إلى عبارات عربية بسيطة للمقدم. */
    private fun arabicError(code: Int, body: String): String {
        val serverMessage = try {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message") ?: ""
        } catch (e: Exception) {
            ""
        }
        return when {
            serverMessage.contains("EMAIL_EXISTS") ->
                "هذا البريد مسجل من قبل، سجّل الدخول بدل إنشاء حساب."
            serverMessage.contains("EMAIL_NOT_FOUND") ||
                serverMessage.contains("INVALID_LOGIN_CREDENTIALS") ->
                "البريد أو كلمة المرور غير صحيحة."
            serverMessage.contains("INVALID_PASSWORD") ->
                "كلمة المرور غير صحيحة."
            serverMessage.contains("WEAK_PASSWORD") ->
                "كلمة المرور ضعيفة، اختر 6 أحرف على الأقل."
            serverMessage.contains("INVALID_EMAIL") ->
                "صيغة البريد الإلكتروني غير صحيحة."
            serverMessage.contains("USER_DISABLED") ->
                MemberLogic.FROZEN_MESSAGE
            serverMessage.contains("TOO_MANY_ATTEMPTS") ->
                "محاولات كثيرة متتالية، انتظر قليلًا ثم حاول."
            serverMessage.contains("API key not valid") || serverMessage.contains("API_KEY_INVALID") ->
                "تعذر إتمام العملية الآن، حاول بعد قليل."
            code == 401 || code == 403 ->
                "تعذر إتمام الطلب، تأكد من تسجيل الدخول وحاول مجددًا."
            code == 404 ->
                "تعذر إتمام العملية الآن، حاول بعد قليل."
            code >= 500 ->
                "الخدمة مشغولة الآن، حاول بعد دقائق."
            else -> "حدث خطأ، حاول مجددًا."
        }
    }
}
