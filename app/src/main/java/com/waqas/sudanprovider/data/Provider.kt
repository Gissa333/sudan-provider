package com.waqas.sudanprovider.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * نوع مقدم الخدمة كما يكتبه تطبيق مقدم الخدمة على الخادم،
 * مع اسمه العربي ونوع الخدمة المقابل في واجهة العميل.
 */
enum class ProviderType(
    val serverValue: String,
    val label: String,
    val serviceType: ServiceType
) {
    RESTAURANT("restaurant", "مطعم", ServiceType.RESTAURANT),
    GROCERY("grocery", "بقالة وسوبرماركت", ServiceType.GROCERY),
    PHARMACY("pharmacy", "صيدلية", ServiceType.PHARMACY),
    SCHOOL_TRANSPORT("school_transport", "ترحيل مدارس", ServiceType.OTHER),
    OTHER("other", "خدمة أخرى", ServiceType.OTHER);

    companion object {
        fun fromServer(value: String?): ProviderType =
            values().firstOrNull { it.serverValue == value?.trim()?.lowercase() } ?: OTHER
    }
}

/**
 * مقدم خدمة حقيقي: مستند providers/{providerUid} كما يضيفه
 * صاحبه من تطبيق مقدم الخدمة. الأسعار Long والأزمنة millis
 * والإحداثيات Double، بالنموذج الموحد حرفيًا.
 */
data class Provider(
    /** معرّف مستند المقدم، وهو معرّف حساب صاحبه نفسه. */
    val id: String,
    val ownerId: String,
    val name: String,
    val type: ProviderType,
    val description: String = "",
    val district: String = "",
    val address: String = "",
    val phone: String = "",
    val deliveryFee: Long = 0L,
    val minOrder: Long = 0L,
    val open: Boolean = true,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    val location: GeoPoint get() = GeoPoint(lat, lng)
    val hasLocation: Boolean get() = location.isValid

    /**
     * واجهة المقدم كمتجر في شاشات العميل الحالية، بأصنافه المتاحة
     * فقط، حتى تعمل السلة وإتمام الطلب كما هما. رسوم التوصيل
     * والحد الأدنى كما حددهما المقدم نفسه.
     */
    fun toStore(products: List<ProviderProduct>): Store = Store(
        id = "provider:$id",
        name = name,
        type = type.serviceType,
        area = district,
        rating = 0.0,
        deliveryMinutes = 0,
        deliveryFee = deliveryFee,
        minOrder = minOrder,
        tagline = description,
        products = products
            .filter { it.providerId == id && it.available }
            .sortedWith(compareBy({ it.category }, { it.name }))
            .map { it.toProduct() },
        provider = this
    )
}

/** صنف عند مقدم خدمة: مستند products/{autoId} بالنموذج الموحد. */
data class ProviderProduct(
    val id: String,
    val providerId: String,
    val providerName: String = "",
    val providerType: String = "",
    val category: String = "",
    val name: String,
    val description: String = "",
    val price: Long = 0L,
    val available: Boolean = true,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun toProduct(): Product = Product(
        id = id,
        name = name,
        unit = "",
        price = price,
        category = category.ifBlank { "أصناف" },
        description = description
    )
}

/** منطق نقي لانتقالات حالة الطلب عند مقدم الخدمة، قابل للاختبار. */
object ProviderLogic {

    /** الحالة التالية التي يستطيع المقدم نقل الطلب إليها، أو null. */
    fun nextStatus(status: OrderStatus): OrderStatus? = when (status) {
        OrderStatus.PENDING -> OrderStatus.ACCEPTED
        OrderStatus.ACCEPTED -> OrderStatus.PREPARING
        OrderStatus.PREPARING -> OrderStatus.READY
        else -> null
    }

    /** اسم زر الانتقال التالي كما يراه المقدم. */
    fun nextActionLabel(status: OrderStatus): String? = when (status) {
        OrderStatus.PENDING -> "قبول الطلب"
        OrderStatus.ACCEPTED -> "بدء التحضير"
        OrderStatus.PREPARING -> "جاهز للاستلام"
        else -> null
    }

    /** الإلغاء من المقدم مسموح قبل الجاهزية فقط. */
    fun canCancel(status: OrderStatus): Boolean =
        status == OrderStatus.PENDING ||
            status == OrderStatus.ACCEPTED ||
            status == OrderStatus.PREPARING

    /** طلب ما زال يحتاج عمل المقدم (لم يجهز ولم ينتهِ). */
    fun needsAction(status: OrderStatus): Boolean =
        nextStatus(status) != null
}
