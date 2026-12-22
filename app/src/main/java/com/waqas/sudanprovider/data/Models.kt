package com.waqas.sudanprovider.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** نوع الخدمة المطلوبة. */
enum class ServiceType(val label: String) {
    GROCERY("مقاضي وبقالة"),
    RESTAURANT("طلب مطعم"),
    PARCEL("توصيل طرد"),
    PHARMACY("صيدلية"),
    HOME_SERVICE("صيانة منزلية"),
    CLEANING("تنظيف"),
    OTHER("خدمة أخرى")
}

/**
 * حالة الطلب الموحدة بين تطبيقات العميل ومقدم الخدمة والتوصيل.
 * القيم المكتوبة على الخادم هي [serverValue] فقط؛ الحالات القديمة
 * (REVIEW/PREPARING/ON_WAY/DELIVERED/CANCELLED من v1.1.0 وما قبلها)
 * تُحوَّل عند القراءة إلى ما يقابلها حتى تبقى الطلبات القديمة
 * والتجريبية مقروءة ومعروضة.
 */
enum class OrderStatus(val serverValue: String, val label: String) {
    PENDING("pending", "بانتظار قبول المقدم"),
    ACCEPTED("accepted", "قبله المقدم"),
    PREPARING("preparing", "قيد التحضير"),
    READY("ready", "جاهز للاستلام"),
    PICKED_UP("picked_up", "استلمه المندوب"),
    ON_THE_WAY("on_the_way", "في الطريق"),
    DELIVERED("delivered", "تم التسليم"),
    CANCELLED("cancelled", "ملغي");

    /** ترتيب المرحلة في خط التتبع؛ الملغي خارج الخط. */
    val stageIndex: Int get() = if (this == CANCELLED) -1 else ordinal

    companion object {
        /** يحوّل أي قيمة خادم (جديدة أو قديمة) إلى الحالة الموحدة. */
        fun fromServer(value: String?): OrderStatus =
            when (value?.trim()?.lowercase()) {
                "pending", "review" -> PENDING
                "accepted" -> ACCEPTED
                "preparing" -> PREPARING
                "ready" -> READY
                "picked_up", "pickedup" -> PICKED_UP
                "on_the_way", "on_way", "onway" -> ON_THE_WAY
                "delivered" -> DELIVERED
                "cancelled", "canceled" -> CANCELLED
                else -> PENDING
            }

        /** توافق مع الحفظ المحلي القديم الذي خزّن اسم الحالة. */
        fun fromName(name: String?): OrderStatus = fromServer(name)
    }
}

data class Product(
    val id: String,
    val name: String,
    val unit: String,
    val price: Long,
    val category: String,
    val description: String = ""
)

data class Store(
    val id: String,
    val name: String,
    val type: ServiceType,
    val area: String,
    val rating: Double,
    val deliveryMinutes: Int,
    val deliveryFee: Long,
    val minOrder: Long,
    val tagline: String,
    val products: List<Product>,
    /** مقدم خدمة حقيقي من الخادم إن كان المتجر واجهته؛ null للتجريبي. */
    val provider: Provider? = null
) {
    val isRealProvider: Boolean get() = provider != null
    val isOpen: Boolean get() = provider?.open ?: true
}

data class CartItem(val product: Product, var quantity: Int) {
    val lineTotal: Long get() = product.price * quantity
}

/** سطر ملخص داخل الطلب بعد إتمامه. */
data class OrderLine(val name: String, val quantity: Int, val unitPrice: Long) {
    val lineTotal: Long get() = unitPrice * quantity
}

/**
 * طلب واحد بالنموذج الموحد بين التطبيقات الثلاثة. الحقول الأولى
 * (type/title/lines/address/phone/notes) للعرض والتوافق مع الطلبات
 * القديمة والتجريبية، وبقية الحقول هي نموذج الخادم حرفيًا:
 * الأزمنة millis، الأسعار Long، الإحداثيات Double.
 */
data class Order(
    val id: String,
    val type: ServiceType,
    val title: String,
    val lines: List<OrderLine>,
    val subtotal: Long,
    val deliveryFee: Long,
    val total: Long,
    val address: String,
    val phone: String,
    val notes: String,
    val createdAt: Long,
    var status: OrderStatus = OrderStatus.PENDING,
    var serverId: String = "",
    // بيانات العميل وموقعه
    val customerName: String = "",
    val customerDistrict: String = "",
    val customerLat: Double = 0.0,
    val customerLng: Double = 0.0,
    // بيانات مقدم الخدمة وموقعه (فارغة في الطلبات التجريبية/السريعة)
    val providerId: String = "",
    val providerName: String = "",
    val providerType: String = "",
    val providerDistrict: String = "",
    val providerAddress: String = "",
    val providerPhone: String = "",
    val providerLat: Double = 0.0,
    val providerLng: Double = 0.0,
    val itemsText: String = "",
    var updatedAt: Long = 0L,
    // طوابع مراحل التنفيذ والتوصيل
    var acceptedAt: Long = 0L,
    var preparingAt: Long = 0L,
    var readyAt: Long = 0L,
    var pickedUpAt: Long = 0L,
    var onTheWayAt: Long = 0L,
    var deliveredAt: Long = 0L,
    var cancelledAt: Long = 0L,
    var cancelReason: String = "",
    // بيانات المندوب وموقعه الحي كما يكتبها تطبيق التوصيل في الطلب
    var courierId: String = "",
    var courierName: String = "",
    var courierPhone: String = "",
    var courierLat: Double = 0.0,
    var courierLng: Double = 0.0,
    var courierUpdatedAt: Long = 0L,
    var courierArrivedAt: Long = 0L,
    // صورتا إثبات الاستلام والتسليم كما يكتبهما تطبيق التوصيل:
    // Base64 لصورة JPEG ووقت التقاطها millis، فارغة/صفر قبل حدوثها.
    var pickupPhoto: String = "",
    var pickupPhotoAt: Long = 0L,
    var deliveryPhoto: String = "",
    var deliveryPhotoAt: Long = 0L,
    // حقول بروتوكول الخدمات الموحدة (اختيارية؛ فارغة/صفر في
    // الطلبات القديمة والتي لا تخصها): نوع الخدمة ومرحلة
    // بروتوكولها، واتفاق ترحيل المدارس وسعره وفترته ووقتاه
    // وطالبه ومدرسته وسائقه، وروشتة الصيدلية وسعرها المؤكد
    // وملاحظتا البديل والتوفر. الأسعار Long والأزمنة millis،
    // ووقتا الاستلام والعودة نص HH:mm.
    var serviceType: String = "",
    var protocolStage: String = "",
    var agreementType: String = "",
    var agreementPrice: Long = 0L,
    var agreementStart: Long = 0L,
    var agreementEnd: Long = 0L,
    var pickupTime: String = "",
    var returnTime: String = "",
    var studentName: String = "",
    var schoolName: String = "",
    var prescriptionPhoto: String = "",
    var confirmedPrice: Long = 0L,
    var substituteNote: String = "",
    var availabilityNote: String = "",
    var driverName: String = ""
) {
    /** طلب من مقدم خدمة حقيقي على الخادم، لا من البيانات التجريبية. */
    val isRealProviderOrder: Boolean get() = providerId.isNotBlank()

    val hasCustomerLocation: Boolean
        get() = GeoPoint(customerLat, customerLng).isValid
    val hasProviderLocation: Boolean
        get() = GeoPoint(providerLat, providerLng).isValid
    val hasCourier: Boolean
        get() = courierId.isNotBlank() || courierName.isNotBlank()
    val hasCourierLocation: Boolean
        get() = GeoPoint(courierLat, courierLng).isValid
    val hasPickupPhoto: Boolean
        get() = pickupPhoto.isNotBlank() || pickupPhotoAt > 0L
    val hasDeliveryPhoto: Boolean
        get() = deliveryPhoto.isNotBlank() || deliveryPhotoAt > 0L
    val hasPrescriptionPhoto: Boolean
        get() = prescriptionPhoto.isNotBlank()

    /**
     * الحالة الفعلية المعروضة. طلبات الخادم والمقدمين الحقيقيين
     * حالتها كما هي على الخادم؛ أما الطلب التجريبي المحلي وحده
     * فيتقدم مع مرور الوقت حتى يرى العميل دورة الطلب كاملة.
     * الإلغاء والتسليم نهائيان.
     */
    fun effectiveStatus(now: Long = System.currentTimeMillis()): OrderStatus {
        if (status == OrderStatus.CANCELLED || status == OrderStatus.DELIVERED) return status
        if (isRealProviderOrder || serverId.isNotBlank()) return status
        val elapsedMinutes = (now - createdAt) / 60_000L
        val byTime = when {
            elapsedMinutes < 2 -> OrderStatus.PENDING
            elapsedMinutes < 10 -> OrderStatus.PREPARING
            elapsedMinutes < 25 -> OrderStatus.ON_THE_WAY
            else -> OrderStatus.DELIVERED
        }
        return if (byTime.stageIndex > status.stageIndex) byTime else status
    }

    /** الإلغاء من العميل مسموح في مرحلة الانتظار (pending) فقط. */
    fun canCancel(now: Long = System.currentTimeMillis()): Boolean =
        effectiveStatus(now) == OrderStatus.PENDING
}

/** مرحلة واحدة في خط تتبع الطلب كما تُعرض للعميل. */
data class TrackingStage(
    val status: OrderStatus,
    val label: String,
    val reached: Boolean,
    val current: Boolean,
    /** وقت بلوغ المرحلة millis، أو صفر إن لم يُسجَّل. */
    val atMillis: Long
)

/** منطق نقي لمراحل التتبع وملخص الأصناف، قابل للاختبار. */
object OrderLogic {

    /** مراحل التتبع السبع بأسمائها العربية وترتيبها. */
    val stageLabels: List<Pair<OrderStatus, String>> = listOf(
        OrderStatus.PENDING to "استلام الطلب",
        OrderStatus.ACCEPTED to "قبول المقدم",
        OrderStatus.PREPARING to "التحضير",
        OrderStatus.READY to "جاهز",
        OrderStatus.PICKED_UP to "استلام المندوب",
        OrderStatus.ON_THE_WAY to "في الطريق",
        OrderStatus.DELIVERED to "تم التسليم"
    )

    /**
     * بصمة دقيقة لبيانات الطلبات كلها بترتيبها: تتساوى بصمتا قائمتين
     * فقط إن تطابق كل حقل معروض أو مؤثر في كل طلب، فلا تُعاد إعادة
     * رسم الواجهة عند التحديث التلقائي إلا عند تغير فعلي. كل حقل
     * يُسبق بطوله حتى لا تلتبس حدود الحقول مهما احتوت النصوص.
     */
    fun ordersFingerprint(orders: List<Order>): String {
        val builder = StringBuilder()
        fun field(value: Any?) {
            val text = value?.toString() ?: ""
            builder.append(text.length).append(':').append(text).append('|')
        }
        field(orders.size)
        orders.forEach { order ->
            field(order.id)
            field(order.serverId)
            field(order.type.name)
            field(order.title)
            field(order.lines.size)
            order.lines.forEach { line ->
                field(line.name)
                field(line.quantity)
                field(line.unitPrice)
            }
            field(order.subtotal)
            field(order.deliveryFee)
            field(order.total)
            field(order.address)
            field(order.phone)
            field(order.notes)
            field(order.createdAt)
            field(order.status.serverValue)
            field(order.customerName)
            field(order.customerDistrict)
            field(order.customerLat)
            field(order.customerLng)
            field(order.providerId)
            field(order.providerName)
            field(order.providerType)
            field(order.providerDistrict)
            field(order.providerAddress)
            field(order.providerPhone)
            field(order.providerLat)
            field(order.providerLng)
            field(order.itemsText)
            field(order.updatedAt)
            field(order.acceptedAt)
            field(order.preparingAt)
            field(order.readyAt)
            field(order.pickedUpAt)
            field(order.onTheWayAt)
            field(order.deliveredAt)
            field(order.cancelledAt)
            field(order.cancelReason)
            field(order.courierId)
            field(order.courierName)
            field(order.courierPhone)
            field(order.courierLat)
            field(order.courierLng)
            field(order.courierUpdatedAt)
            field(order.courierArrivedAt)
            // الصورتان Base64 طويلتان: طولهما وبصمتهما يكفيان لرصد
            // وصولهما أو تبدلهما دون تضخيم نص البصمة كل تحديث.
            field(order.pickupPhoto.length)
            field(order.pickupPhoto.hashCode())
            field(order.pickupPhotoAt)
            field(order.deliveryPhoto.length)
            field(order.deliveryPhoto.hashCode())
            field(order.deliveryPhotoAt)
            // حقول بروتوكول الخدمة: تغيّر أي منها (مرحلة، اتفاق،
            // سعر مؤكد، بديل) تغيّر فعلي يعيد رسم القسم والتفاصيل.
            field(order.serviceType)
            field(order.protocolStage)
            field(order.agreementType)
            field(order.agreementPrice)
            field(order.agreementStart)
            field(order.agreementEnd)
            field(order.pickupTime)
            field(order.returnTime)
            field(order.studentName)
            field(order.schoolName)
            field(order.prescriptionPhoto.length)
            field(order.prescriptionPhoto.hashCode())
            field(order.confirmedPrice)
            field(order.substituteNote)
            field(order.availabilityNote)
            field(order.driverName)
        }
        return builder.toString()
    }

    private fun stageTime(order: Order, status: OrderStatus): Long = when (status) {
        OrderStatus.PENDING -> order.createdAt
        OrderStatus.ACCEPTED -> order.acceptedAt
        OrderStatus.PREPARING -> order.preparingAt
        OrderStatus.READY -> order.readyAt
        OrderStatus.PICKED_UP -> order.pickedUpAt
        OrderStatus.ON_THE_WAY -> order.onTheWayAt
        OrderStatus.DELIVERED -> order.deliveredAt
        OrderStatus.CANCELLED -> order.cancelledAt
    }

    /**
     * خط المراحل لطلب: المرحلة الحالية وما قبلها مُبلَّغة، بأوقاتها
     * إن سجّلها المقدم أو المندوب. الطلب الملغي لا خط له.
     */
    fun trackingStages(
        order: Order,
        now: Long = System.currentTimeMillis()
    ): List<TrackingStage> {
        val current = order.effectiveStatus(now)
        if (current == OrderStatus.CANCELLED) return emptyList()
        return stageLabels.map { (status, label) ->
            TrackingStage(
                status = status,
                label = label,
                reached = status.stageIndex <= current.stageIndex,
                current = status == current,
                atMillis = stageTime(order, status)
            )
        }
    }

    /**
     * ملخص الأصناف نصيًا كما يُكتب في itemsText ويقرأه المقدم
     * والمندوب: سطر لكل صنف «الكمية × الاسم — مجموع السطر».
     */
    fun itemsText(lines: List<OrderLine>): String =
        lines.joinToString("\n") { "${it.quantity} × ${it.name} — ${it.lineTotal}" }

    /** يفك itemsText إلى أسطر عند غياب lines في طلبات المقدمين. */
    fun parseItemsText(text: String): List<OrderLine> =
        text.lines().mapNotNull { raw ->
            val line = raw.trim()
            if (line.isBlank()) return@mapNotNull null
            val match = ITEM_LINE.matchEntire(line)
            if (match == null) {
                OrderLine(line, 1, 0L)
            } else {
                val quantity = match.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                val lineTotal = match.groupValues[3].toLongOrNull() ?: 0L
                OrderLine(
                    name = match.groupValues[2].trim(),
                    quantity = quantity,
                    unitPrice = if (quantity > 0) lineTotal / quantity else lineTotal
                )
            }
        }

    private val ITEM_LINE = Regex("""(\d+)\s*×\s*(.+?)\s*—\s*(\d+)""")
}

enum class SchoolPlan(val label: String) {
    WEEKLY("أسبوعي"),
    MONTHLY("شهري")
}

enum class TripDirection(val label: String) {
    TO_SCHOOL("ذهاب فقط"),
    FROM_SCHOOL("عودة فقط"),
    BOTH("ذهاب وعودة")
}

data class SchoolBooking(
    val id: String,
    val studentName: String,
    val school: String,
    val area: String,
    val pickupPoint: String,
    val plan: SchoolPlan,
    val direction: TripDirection,
    val daysPerWeek: Int,
    val price: Long,
    val phone: String,
    val notes: String,
    val createdAt: Long,
    var confirmed: Boolean = false,
    var cancelled: Boolean = false,
    var serverId: String = ""
) {
    fun statusLabel(now: Long = System.currentTimeMillis()): String = when {
        cancelled -> "ملغي"
        confirmed || now - createdAt > 3 * 60_000L -> "مؤكد"
        else -> "قيد المراجعة"
    }
}

data class Profile(
    var name: String = "",
    var phone: String = "",
    var area: String = "",
    var address: String = "",
    /** موقع العميل الملتقط من الجهاز أو المدخل يدويًا؛ صفر يعني غير معروف. */
    var latitude: Double = 0.0,
    var longitude: Double = 0.0
) {
    val hasLocation: Boolean get() = GeoPoint(latitude, longitude).isValid
}

/**
 * جلسة حساب العميل فقط. إعدادات الخادم خاصة ومدمجة داخليًا في
 * التطبيق (FirebaseConfig) ولا تُحفظ هنا ولا تُعدَّل من الواجهة.
 */
data class ServerSettings(
    var email: String = "",
    var uid: String = "",
    var idToken: String = "",
    var refreshToken: String = "",
    var tokenExpiresAt: Long = 0L,
    /** آخر حالة عضو معروفة، لتطبيق التجميد فور فتح التطبيق. */
    var memberStatus: MemberStatus = MemberStatus.UNKNOWN
) {
    val isSignedIn: Boolean get() = uid.isNotBlank() && idToken.isNotBlank()
}
