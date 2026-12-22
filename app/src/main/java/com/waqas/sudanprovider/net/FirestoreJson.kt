package com.waqas.sudanprovider.net

import com.waqas.sudanprovider.data.Member
import com.waqas.sudanprovider.data.MemberStatus
import com.waqas.sudanprovider.data.Order
import com.waqas.sudanprovider.data.OrderLine
import com.waqas.sudanprovider.data.OrderLogic
import com.waqas.sudanprovider.data.AgreementType
import com.waqas.sudanprovider.data.OrderStatus
import com.waqas.sudanprovider.data.ProtocolStage
import com.waqas.sudanprovider.data.Provider
import com.waqas.sudanprovider.data.ProviderProduct
import com.waqas.sudanprovider.data.ProviderType
import com.waqas.sudanprovider.data.SchoolBooking
import com.waqas.sudanprovider.data.SchoolPlan
import com.waqas.sudanprovider.data.ServiceType
import com.waqas.sudanprovider.data.TripDirection
import org.json.JSONArray
import org.json.JSONObject

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * ترميز وفك ترميز مستندات Cloud Firestore بصيغة REST الرسمية:
 * كل قيمة تُغلّف بنوعها مثل {"stringValue": "..."} و{"integerValue": "5"}.
 * منطق نقي قابل للاختبار دون شبكة.
 *
 * نموذج البيانات موحد بين تطبيقات العميل ومقدم الخدمة والتوصيل:
 * الأزمنة millis Long، الأسعار Long، الإحداثيات Double.
 */
object FirestoreJson {

    /** يحوّل قيمة Kotlin إلى قيمة Firestore مغلفة بالنوع. */
    fun encodeValue(value: Any?): JSONObject = when (value) {
        null -> JSONObject().put("nullValue", JSONObject.NULL)
        is String -> JSONObject().put("stringValue", value)
        is Boolean -> JSONObject().put("booleanValue", value)
        is Int -> JSONObject().put("integerValue", value.toString())
        is Long -> JSONObject().put("integerValue", value.toString())
        is Double -> JSONObject().put("doubleValue", value)
        is Float -> JSONObject().put("doubleValue", value.toDouble())
        is List<*> -> {
            val array = JSONArray()
            value.forEach { array.put(encodeValue(it)) }
            JSONObject().put("arrayValue", JSONObject().put("values", array))
        }
        is Map<*, *> -> {
            val fields = JSONObject()
            value.forEach { (k, v) -> fields.put(k.toString(), encodeValue(v)) }
            JSONObject().put("mapValue", JSONObject().put("fields", fields))
        }
        else -> JSONObject().put("stringValue", value.toString())
    }

    /** يفك قيمة Firestore مغلفة بالنوع إلى قيمة Kotlin. */
    fun decodeValue(json: JSONObject): Any? = when {
        json.has("stringValue") -> json.optString("stringValue")
        json.has("booleanValue") -> json.optBoolean("booleanValue")
        json.has("integerValue") -> json.optString("integerValue").toLongOrNull() ?: 0L
        json.has("doubleValue") -> json.optDouble("doubleValue", 0.0)
        json.has("timestampValue") -> json.optString("timestampValue")
        json.has("arrayValue") -> {
            val values = json.optJSONObject("arrayValue")?.optJSONArray("values") ?: JSONArray()
            val list = mutableListOf<Any?>()
            for (i in 0 until values.length()) {
                list.add(decodeValue(values.getJSONObject(i)))
            }
            list
        }
        json.has("mapValue") -> {
            val fields = json.optJSONObject("mapValue")?.optJSONObject("fields") ?: JSONObject()
            decodeFields(fields)
        }
        else -> null
    }

    /** يرمّز خريطة حقول كاملة إلى كائن fields الخاص بـ Firestore. */
    fun encodeFields(fields: Map<String, Any?>): JSONObject {
        val result = JSONObject()
        fields.forEach { (k, v) -> result.put(k, encodeValue(v)) }
        return result
    }

    /** يفك كائن fields إلى خريطة قيم Kotlin. */
    fun decodeFields(fields: JSONObject): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        val keys = fields.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = decodeValue(fields.getJSONObject(key))
        }
        return result
    }

    /** جسم طلب إنشاء مستند: {"fields": {...}} */
    fun documentBody(fields: Map<String, Any?>): JSONObject =
        JSONObject().put("fields", encodeFields(fields))

    private fun Map<String, Any?>.str(key: String): String =
        this[key]?.toString() ?: ""

    private fun Map<String, Any?>.long(key: String): Long =
        (this[key] as? Number)?.toLong() ?: 0L

    private fun Map<String, Any?>.double(key: String): Double =
        (this[key] as? Number)?.toDouble() ?: 0.0

    private fun Map<String, Any?>.bool(key: String, default: Boolean = false): Boolean =
        this[key] as? Boolean ?: default

    // ---------- الطلبات بالنموذج الموحد ----------

    /**
     * حقول طلب كاملة: نموذج الخادم الموحد حرفيًا (بيانات العميل
     * والمقدم والمندوب والمراحل) زائد حقول توافق قديمة
     * (localId/type/title/lines/address/phone/notes) حتى تبقى
     * الطلبات مقروءة في النسخ الأقدم. الحالة تُكتب بقيمتها
     * الموحدة مثل "pending" لا باسمها القديم.
     */
    fun orderToFields(order: Order, ownerId: String): Map<String, Any?> = linkedMapOf(
        "ownerId" to ownerId,
        "customerName" to order.customerName,
        "customerPhone" to order.phone,
        "customerDistrict" to order.customerDistrict,
        "customerAddress" to order.address,
        "customerLat" to order.customerLat,
        "customerLng" to order.customerLng,
        "providerId" to order.providerId,
        "providerName" to order.providerName.ifBlank { order.title },
        "providerType" to order.providerType,
        "providerDistrict" to order.providerDistrict,
        "providerAddress" to order.providerAddress,
        "providerPhone" to order.providerPhone,
        "providerLat" to order.providerLat,
        "providerLng" to order.providerLng,
        "itemsText" to order.itemsText.ifBlank { OrderLogic.itemsText(order.lines) },
        "subtotal" to order.subtotal,
        "deliveryFee" to order.deliveryFee,
        "total" to order.total,
        "status" to order.status.serverValue,
        "createdAt" to order.createdAt,
        "updatedAt" to if (order.updatedAt > 0L) order.updatedAt else order.createdAt,
        "acceptedAt" to order.acceptedAt,
        "preparingAt" to order.preparingAt,
        "readyAt" to order.readyAt,
        "pickedUpAt" to order.pickedUpAt,
        "onTheWayAt" to order.onTheWayAt,
        "deliveredAt" to order.deliveredAt,
        "cancelledAt" to order.cancelledAt,
        "cancelReason" to order.cancelReason,
        "courierId" to order.courierId,
        "courierName" to order.courierName,
        "courierPhone" to order.courierPhone,
        "courierLat" to order.courierLat,
        "courierLng" to order.courierLng,
        "courierUpdatedAt" to order.courierUpdatedAt,
        "courierArrivedAt" to order.courierArrivedAt,
        // صورتا إثبات الاستلام والتسليم (Base64 JPEG) ووقتاهما
        "pickupPhoto" to order.pickupPhoto,
        "pickupPhotoAt" to order.pickupPhotoAt,
        "deliveryPhoto" to order.deliveryPhoto,
        "deliveryPhotoAt" to order.deliveryPhotoAt,
        // حقول بروتوكول الخدمات الموحدة الاختيارية حرفيًا
        "serviceType" to order.serviceType.ifBlank { order.providerType },
        "protocolStage" to order.protocolStage,
        "agreementType" to order.agreementType,
        "agreementPrice" to order.agreementPrice,
        "agreementStart" to order.agreementStart,
        "agreementEnd" to order.agreementEnd,
        "pickupTime" to order.pickupTime,
        "returnTime" to order.returnTime,
        "studentName" to order.studentName,
        "schoolName" to order.schoolName,
        "prescriptionPhoto" to order.prescriptionPhoto,
        "confirmedPrice" to order.confirmedPrice,
        "substituteNote" to order.substituteNote,
        "availabilityNote" to order.availabilityNote,
        "driverName" to order.driverName,
        // توافق مع طلبات v1.1.0 والتجريبية
        "localId" to order.id,
        "type" to order.type.name,
        "title" to order.title,
        "lines" to order.lines.map {
            mapOf("name" to it.name, "quantity" to it.quantity, "unitPrice" to it.unitPrice)
        },
        "address" to order.address,
        "phone" to order.phone,
        "notes" to order.notes
    )

    /**
     * يفك طلبًا من الخادم بكل حقوله الجديدة، ويحوّل الحالات
     * القديمة (REVIEW/PREPARING/ON_WAY/DELIVERED/CANCELLED) إلى
     * الموحدة، ويستكمل العرض من الحقول القديمة أو itemsText
     * عند غياب lines.
     */
    fun orderFromFields(fields: Map<String, Any?>, serverId: String): Order {
        val rawLines = fields["lines"] as? List<*> ?: emptyList<Any?>()
        var lines = rawLines.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            OrderLine(
                name = map["name"]?.toString() ?: "",
                quantity = (map["quantity"] as? Number)?.toInt() ?: 1,
                unitPrice = (map["unitPrice"] as? Number)?.toLong() ?: 0L
            )
        }
        val itemsText = fields.str("itemsText")
        if (lines.isEmpty() && itemsText.isNotBlank()) {
            lines = OrderLogic.parseItemsText(itemsText)
        }
        val providerType = fields.str("providerType")
        val serviceType = fields.str("serviceType")
        val type = ServiceType.values().firstOrNull { it.name == fields.str("type") }
            ?: if (serviceType.isNotBlank()) {
                ProviderType.fromServer(serviceType).serviceType
            } else if (providerType.isNotBlank()) {
                ProviderType.fromServer(providerType).serviceType
            } else {
                ServiceType.GROCERY
            }
        return Order(
            id = fields.str("localId").ifBlank { serverId },
            type = type,
            title = fields.str("title").ifBlank { fields.str("providerName") },
            lines = lines,
            subtotal = fields.long("subtotal"),
            deliveryFee = fields.long("deliveryFee"),
            total = fields.long("total"),
            address = fields.str("customerAddress").ifBlank { fields.str("address") },
            phone = fields.str("customerPhone").ifBlank { fields.str("phone") },
            notes = fields.str("notes"),
            createdAt = fields.long("createdAt"),
            status = OrderStatus.fromServer(fields.str("status")),
            serverId = serverId,
            customerName = fields.str("customerName"),
            customerDistrict = fields.str("customerDistrict"),
            customerLat = fields.double("customerLat"),
            customerLng = fields.double("customerLng"),
            providerId = fields.str("providerId"),
            providerName = fields.str("providerName"),
            providerType = providerType,
            providerDistrict = fields.str("providerDistrict"),
            providerAddress = fields.str("providerAddress"),
            providerPhone = fields.str("providerPhone"),
            providerLat = fields.double("providerLat"),
            providerLng = fields.double("providerLng"),
            itemsText = itemsText,
            updatedAt = fields.long("updatedAt"),
            acceptedAt = fields.long("acceptedAt"),
            preparingAt = fields.long("preparingAt"),
            readyAt = fields.long("readyAt"),
            pickedUpAt = fields.long("pickedUpAt"),
            onTheWayAt = fields.long("onTheWayAt"),
            deliveredAt = fields.long("deliveredAt"),
            cancelledAt = fields.long("cancelledAt"),
            cancelReason = fields.str("cancelReason"),
            courierId = fields.str("courierId"),
            courierName = fields.str("courierName"),
            courierPhone = fields.str("courierPhone"),
            courierLat = fields.double("courierLat"),
            courierLng = fields.double("courierLng"),
            courierUpdatedAt = fields.long("courierUpdatedAt"),
            courierArrivedAt = fields.long("courierArrivedAt"),
            pickupPhoto = fields.str("pickupPhoto"),
            pickupPhotoAt = fields.long("pickupPhotoAt"),
            deliveryPhoto = fields.str("deliveryPhoto"),
            deliveryPhotoAt = fields.long("deliveryPhotoAt"),
            serviceType = serviceType,
            protocolStage = fields.str("protocolStage"),
            agreementType = fields.str("agreementType"),
            agreementPrice = fields.long("agreementPrice"),
            agreementStart = fields.long("agreementStart"),
            agreementEnd = fields.long("agreementEnd"),
            pickupTime = fields.str("pickupTime"),
            returnTime = fields.str("returnTime"),
            studentName = fields.str("studentName"),
            schoolName = fields.str("schoolName"),
            prescriptionPhoto = fields.str("prescriptionPhoto"),
            confirmedPrice = fields.long("confirmedPrice"),
            substituteNote = fields.str("substituteNote"),
            availabilityNote = fields.str("availabilityNote"),
            driverName = fields.str("driverName")
        )
    }

    /**
     * الحقول الوحيدة التي يكتبها العميل عند إلغاء طلبه في مرحلة
     * الانتظار، كما تسمح قواعد الأمان حرفيًا.
     */
    fun orderCancelPatch(now: Long, reason: String): Map<String, Any?> = linkedMapOf(
        "status" to OrderStatus.CANCELLED.serverValue,
        "cancelledAt" to now,
        "cancelReason" to reason,
        "updatedAt" to now
    )

    // ---------- مقدمو الخدمة وأصنافهم ----------

    /** يفك مستند providers/{providerUid} كما أضافه المقدم. */
    fun providerFromFields(fields: Map<String, Any?>, id: String): Provider = Provider(
        id = id,
        ownerId = fields.str("ownerId").ifBlank { id },
        name = fields.str("name"),
        type = ProviderType.fromServer(fields.str("type")),
        description = fields.str("description"),
        district = fields.str("district"),
        address = fields.str("address"),
        phone = fields.str("phone"),
        deliveryFee = fields.long("deliveryFee"),
        minOrder = fields.long("minOrder"),
        open = fields.bool("open", default = true),
        lat = fields.double("lat"),
        lng = fields.double("lng"),
        createdAt = fields.long("createdAt"),
        updatedAt = fields.long("updatedAt")
    )

    /** يفك مستند products/{autoId} من أصناف مقدم خدمة. */
    fun productFromFields(fields: Map<String, Any?>, id: String): ProviderProduct =
        ProviderProduct(
            id = id,
            providerId = fields.str("providerId"),
            providerName = fields.str("providerName"),
            providerType = fields.str("providerType"),
            category = fields.str("category"),
            name = fields.str("name"),
            description = fields.str("description"),
            price = fields.long("price"),
            available = fields.bool("available", default = true),
            createdAt = fields.long("createdAt"),
            updatedAt = fields.long("updatedAt")
        )

    /** حقول مستند providers/{uid} كاملة كما يكتبها المقدم. */
    fun providerToFields(provider: Provider): Map<String, Any?> = linkedMapOf(
        "ownerId" to provider.ownerId,
        "name" to provider.name,
        "type" to provider.type.serverValue,
        "description" to provider.description,
        "district" to provider.district,
        "address" to provider.address,
        "phone" to provider.phone,
        "deliveryFee" to provider.deliveryFee,
        "minOrder" to provider.minOrder,
        "open" to provider.open,
        "lat" to provider.lat,
        "lng" to provider.lng,
        "createdAt" to provider.createdAt,
        "updatedAt" to provider.updatedAt
    )

    /** حقول مستند products/{autoId} كاملة كما يكتبها المقدم. */
    fun productToFields(product: ProviderProduct): Map<String, Any?> = linkedMapOf(
        "providerId" to product.providerId,
        "providerName" to product.providerName,
        "providerType" to product.providerType,
        "category" to product.category,
        "name" to product.name,
        "description" to product.description,
        "price" to product.price,
        "available" to product.available,
        "createdAt" to product.createdAt,
        "updatedAt" to product.updatedAt
    )

    /**
     * الحقول الوحيدة التي يكتبها المقدم عند تغيير حالة طلبه:
     * الحالة ومرحلة بروتوكولها وطابعها وupdatedAt، وسبب الإلغاء
     * عند الإلغاء، كما تسمح قواعد الأمان حرفيًا. القبول يبقي
     * المرحلة `requested` حتى يبدأ التحضير فتصير `preparing`.
     */
    fun providerOrderPatch(
        status: OrderStatus,
        now: Long,
        cancelReason: String = ""
    ): Map<String, Any?> {
        val patch = linkedMapOf<String, Any?>(
            "status" to status.serverValue,
            "updatedAt" to now
        )
        when (status) {
            OrderStatus.ACCEPTED -> {
                patch["acceptedAt"] = now
                patch["protocolStage"] = ProtocolStage.REQUESTED.serverValue
            }
            OrderStatus.PREPARING -> {
                patch["preparingAt"] = now
                patch["protocolStage"] = ProtocolStage.PREPARING.serverValue
            }
            OrderStatus.READY -> {
                patch["readyAt"] = now
                patch["protocolStage"] = ProtocolStage.READY.serverValue
            }
            OrderStatus.CANCELLED -> {
                patch["cancelledAt"] = now
                patch["cancelReason"] = cancelReason
                patch["protocolStage"] = ProtocolStage.CANCELLED.serverValue
            }
            else -> Unit
        }
        return patch
    }

    // ---------- رقع بروتوكولات الخدمات عند المقدم ----------
    // كل رقعة تكتب حقول انتقالها وحدها كما تسمح قواعد الأمان:
    // لا serviceType ولا studentName ولا schoolName ولا
    // prescriptionPhoto، فهي حقول العميل لا يمسّها المقدم.

    /**
     * عرض اتفاق ترحيل المدارس: سعر الفترة بحسب نوعه وبدايته
     * ونهايته millis ووقتا الاستلام والعودة واسم السائق،
     * فيصير الطلب `accepted` بمرحلة `agreement_offered`
     * بانتظار تأكيد العميل.
     */
    fun providerAgreementPatch(
        now: Long,
        agreementType: AgreementType,
        agreementPrice: Long,
        agreementStart: Long,
        agreementEnd: Long,
        pickupTime: String,
        returnTime: String,
        driverName: String
    ): Map<String, Any?> = linkedMapOf(
        "status" to OrderStatus.ACCEPTED.serverValue,
        "protocolStage" to ProtocolStage.AGREEMENT_OFFERED.serverValue,
        "agreementType" to agreementType.serverValue,
        "agreementPrice" to agreementPrice,
        "agreementStart" to agreementStart,
        "agreementEnd" to agreementEnd,
        "pickupTime" to pickupTime,
        "returnTime" to returnTime,
        "driverName" to driverName,
        "acceptedAt" to now,
        "updatedAt" to now
    )

    /**
     * «رحلة اليوم جاهزة» بعد تفعيل العميل للاتفاق: الحالة
     * `ready` ليراها السائق/المندوب، والمرحلة `trip_ready`.
     */
    fun providerTripReadyPatch(now: Long): Map<String, Any?> = linkedMapOf(
        "status" to OrderStatus.READY.serverValue,
        "protocolStage" to ProtocolStage.TRIP_READY.serverValue,
        "readyAt" to now,
        "updatedAt" to now
    )

    /**
     * تأكيد الصيدلية للتوفر والسعر النهائي والبديل إن وُجد:
     * ببديل تصير المرحلة `substitution_offered`، وبلا بديل
     * تبقى `availability_check` مع `confirmedPrice` بانتظار
     * تأكيد العميل للسعر. الحالة العامة لا تتغير قبل تأكيده.
     */
    fun providerPharmacyConfirmPatch(
        now: Long,
        confirmedPrice: Long,
        availabilityNote: String,
        substituteNote: String
    ): Map<String, Any?> = linkedMapOf(
        "protocolStage" to if (substituteNote.isBlank()) {
            ProtocolStage.AVAILABILITY_CHECK.serverValue
        } else {
            ProtocolStage.SUBSTITUTION_OFFERED.serverValue
        },
        "confirmedPrice" to confirmedPrice,
        "availabilityNote" to availabilityNote,
        "substituteNote" to substituteNote,
        "updatedAt" to now
    )

    /**
     * تأكيد البقالة توفر كل الأصناف وبدء التحضير مباشرة:
     * الحالة والمرحلة `preparing` مع طابعي القبول والتحضير.
     */
    fun providerGroceryAvailablePatch(
        now: Long,
        availabilityNote: String = ""
    ): Map<String, Any?> {
        val patch = linkedMapOf<String, Any?>(
            "status" to OrderStatus.PREPARING.serverValue,
            "protocolStage" to ProtocolStage.PREPARING.serverValue,
            "acceptedAt" to now,
            "preparingAt" to now,
            "updatedAt" to now
        )
        if (availabilityNote.isNotBlank()) {
            patch["availabilityNote"] = availabilityNote
        }
        return patch
    }

    /**
     * عرض البقالة استبدال صنف غير متوفر بملاحظة البديل،
     * وسعر مؤكد اختياري إن تغيّر الإجمالي، بانتظار موافقة
     * العميل بمرحلة `substitution_offered`.
     */
    fun providerGrocerySubstitutePatch(
        now: Long,
        substituteNote: String,
        confirmedPrice: Long = 0L,
        availabilityNote: String = ""
    ): Map<String, Any?> {
        val patch = linkedMapOf<String, Any?>(
            "protocolStage" to ProtocolStage.SUBSTITUTION_OFFERED.serverValue,
            "substituteNote" to substituteNote,
            "availabilityNote" to availabilityNote,
            "updatedAt" to now
        )
        if (confirmedPrice > 0L) patch["confirmedPrice"] = confirmedPrice
        return patch
    }

    /**
     * بدء التحضير بعد تأكيد العميل للسعر أو موافقته على
     * البديل (صيدلية وبقالة): الحالة والمرحلة `preparing`.
     */
    fun providerPreparePatch(now: Long): Map<String, Any?> = linkedMapOf(
        "status" to OrderStatus.PREPARING.serverValue,
        "protocolStage" to ProtocolStage.PREPARING.serverValue,
        "preparingAt" to now,
        "updatedAt" to now
    )

    // ---------- حجوزات ترحيل المدارس ----------

    fun bookingToFields(booking: SchoolBooking, ownerId: String): Map<String, Any?> = linkedMapOf(
        "ownerId" to ownerId,
        "localId" to booking.id,
        "studentName" to booking.studentName,
        "school" to booking.school,
        "area" to booking.area,
        "pickupPoint" to booking.pickupPoint,
        "plan" to booking.plan.name,
        "direction" to booking.direction.name,
        "daysPerWeek" to booking.daysPerWeek,
        "price" to booking.price,
        "phone" to booking.phone,
        "notes" to booking.notes,
        "createdAt" to booking.createdAt,
        "confirmed" to booking.confirmed,
        "cancelled" to booking.cancelled
    )

    fun bookingFromFields(fields: Map<String, Any?>, serverId: String): SchoolBooking =
        SchoolBooking(
            id = fields.str("localId").ifBlank { serverId },
            studentName = fields.str("studentName"),
            school = fields.str("school"),
            area = fields.str("area"),
            pickupPoint = fields.str("pickupPoint"),
            plan = SchoolPlan.values().firstOrNull { it.name == fields.str("plan") }
                ?: SchoolPlan.MONTHLY,
            direction = TripDirection.values()
                .firstOrNull { it.name == fields.str("direction") }
                ?: TripDirection.BOTH,
            daysPerWeek = (fields["daysPerWeek"] as? Number)?.toInt() ?: 5,
            price = fields.long("price"),
            phone = fields.str("phone"),
            notes = fields.str("notes"),
            createdAt = fields.long("createdAt"),
            confirmed = fields.bool("confirmed"),
            cancelled = fields.bool("cancelled"),
            serverId = serverId
        )

    // ---------- مستند العضو users/{uid} ----------

    /**
     * حقول إنشاء مستند العضو عند أول دخول. الحالة والدور ثابتان
     * هنا (active/member) ونوع الحساب provider من تطبيق مقدم
     * الخدمة، ولا يملك المقدم تغيير status أو role بعد ذلك.
     */
    fun memberToFields(member: Member): Map<String, Any?> = linkedMapOf(
        "email" to member.email,
        "name" to member.name,
        "phone" to member.phone,
        "district" to member.district,
        "status" to MemberStatus.ACTIVE.serverValue,
        "role" to Member.ROLE_MEMBER,
        "accountType" to Member.ACCOUNT_PROVIDER,
        "createdAt" to member.createdAt,
        "lastLoginAt" to member.lastLoginAt
    )

    fun memberFromFields(fields: Map<String, Any?>, uid: String): Member = Member(
        uid = uid,
        email = fields.str("email"),
        name = fields.str("name"),
        phone = fields.str("phone"),
        district = fields.str("district"),
        status = MemberStatus.fromServer(fields.str("status")),
        role = fields.str("role").ifBlank { Member.ROLE_MEMBER },
        accountType = fields.str("accountType").ifBlank { Member.ACCOUNT_CUSTOMER },
        createdAt = fields.long("createdAt"),
        lastLoginAt = fields.long("lastLoginAt")
    )

    /**
     * الحقول الوحيدة التي يحدّثها المقدم في مستنده عند المزامنة:
     * بياناته ووقت آخر دخول ونوع حسابه provider. لا status ولا
     * role ولا email إطلاقًا. القيم الفارغة لا تمسح بيانات محفوظة.
     */
    fun memberProfilePatch(
        name: String,
        phone: String,
        district: String,
        lastLoginAt: Long
    ): Map<String, Any?> {
        val patch = linkedMapOf<String, Any?>()
        if (name.isNotBlank()) patch["name"] = name
        if (phone.isNotBlank()) patch["phone"] = phone
        if (district.isNotBlank()) patch["district"] = district
        patch["accountType"] = Member.ACCOUNT_PROVIDER
        patch["lastLoginAt"] = lastLoginAt
        return patch
    }

    // ---------- استعلامات runQuery ----------

    /** جسم استعلام runQuery لجلب مستندات المستخدم وحده من مجموعة. */
    fun ownerQueryBody(collection: String, ownerId: String): JSONObject =
        equalityQueryBody(collection, "ownerId", ownerId, limit = 100)

    /** استعلام مساواة على حقل واحد، تثبته قواعد الأمان من الشرط نفسه. */
    fun equalityQueryBody(
        collection: String,
        field: String,
        value: String,
        limit: Int = 100
    ): JSONObject {
        val where = JSONObject().put(
            "fieldFilter",
            JSONObject()
                .put("field", JSONObject().put("fieldPath", field))
                .put("op", "EQUAL")
                .put("value", JSONObject().put("stringValue", value))
        )
        val structured = JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", collection)))
            .put("where", where)
            .put("limit", limit)
        return JSONObject().put("structuredQuery", structured)
    }

    /**
     * استعلام مجموعة كاملة بلا شرط، للمجموعات التي يقرأها كل
     * مسجل دخول (providers وproducts).
     */
    fun collectionQueryBody(collection: String, limit: Int = 100): JSONObject {
        val structured = JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", collection)))
            .put("limit", limit)
        return JSONObject().put("structuredQuery", structured)
    }
}
