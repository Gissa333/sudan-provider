package com.waqas.sudanprovider.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * سلة تسوق مرتبطة بمتجر واحد. منطق نقي قابل للاختبار:
 * إضافة/إنقاص الكميات، المجموع الفرعي، رسوم التوصيل، والحد الأدنى.
 */
class Cart {
    var store: Store? = null
        private set

    private val items = LinkedHashMap<String, CartItem>()

    val lines: List<CartItem> get() = items.values.toList()
    val isEmpty: Boolean get() = items.isEmpty()
    val itemCount: Int get() = items.values.sumOf { it.quantity }
    val subtotal: Long get() = items.values.sumOf { it.lineTotal }

    /**
     * رسوم التوصيل. عند مقدم خدمة حقيقي رسمه كما حدده هو دائمًا،
     * بلا إعفاء؛ وفي المتاجر التجريبية مجانية عند بلوغ حد الإعفاء.
     */
    val deliveryFee: Long
        get() {
            val s = store ?: return 0L
            if (items.isEmpty()) return 0L
            if (s.isRealProvider) return s.deliveryFee
            return if (subtotal >= FREE_DELIVERY_THRESHOLD) 0L else s.deliveryFee
        }

    val total: Long get() = subtotal + deliveryFee

    /** المبلغ المتبقي لبلوغ الحد الأدنى للطلب (صفر إن اكتمل). */
    val missingForMinOrder: Long
        get() {
            val s = store ?: return 0L
            return maxOf(0L, s.minOrder - subtotal)
        }

    val meetsMinOrder: Boolean get() = !isEmpty && missingForMinOrder == 0L

    fun quantityOf(productId: String): Int = items[productId]?.quantity ?: 0

    /**
     * يضيف منتجًا من متجر. إن كانت السلة لمتجر آخر تُفرّغ أولًا
     * (طلب واحد من متجر واحد) ويُرجع true لتنبيه العميل.
     */
    fun add(store: Store, product: Product): Boolean {
        var clearedOtherStore = false
        if (this.store?.id != store.id) {
            if (items.isNotEmpty()) clearedOtherStore = true
            items.clear()
            this.store = store
        }
        val existing = items[product.id]
        if (existing == null) {
            items[product.id] = CartItem(product, 1)
        } else {
            existing.quantity += 1
        }
        return clearedOtherStore
    }

    /** ينقص كمية منتج؛ يحذفه عند الوصول إلى صفر. */
    fun decrement(productId: String) {
        val existing = items[productId] ?: return
        if (existing.quantity <= 1) items.remove(productId) else existing.quantity -= 1
        if (items.isEmpty()) store = null
    }

    fun remove(productId: String) {
        items.remove(productId)
        if (items.isEmpty()) store = null
    }

    fun clear() {
        items.clear()
        store = null
    }

    fun toOrderLines(): List<OrderLine> =
        lines.map { OrderLine(it.product.name, it.quantity, it.product.price) }

    companion object {
        /** حد الإعفاء من رسوم التوصيل بالجنيه السوداني. */
        const val FREE_DELIVERY_THRESHOLD = 60_000L
    }
}

/** حسابات الأسعار النقية: ترحيل المدارس وتنسيق المبالغ. */
object Pricing {

    /** أجرة المشوار الواحد داخل الحي نفسه بالجنيه السوداني. */
    const val BASE_TRIP_FARE = 2_500L

    /**
     * تقدير سعر اشتراك ترحيل المدارس.
     * @param distanceFactor معامل بُعد الحي (1.0 قريب، 1.4 متوسط، 1.8 بعيد)
     */
    fun schoolEstimate(
        plan: SchoolPlan,
        direction: TripDirection,
        daysPerWeek: Int,
        distanceFactor: Double
    ): Long {
        val days = daysPerWeek.coerceIn(1, 7)
        val tripsPerDay = if (direction == TripDirection.BOTH) 2 else 1
        val weeklyTrips = days * tripsPerDay
        val weekly = BASE_TRIP_FARE * weeklyTrips * distanceFactor
        val raw = when (plan) {
            SchoolPlan.WEEKLY -> weekly
            // الشهري: أربعة أسابيع وثلث تقريبًا مع خصم اشتراك 10%.
            SchoolPlan.MONTHLY -> weekly * 4.33 * 0.90
        }
        // تقريب لأقرب 500 جنيه لأسعار نظيفة.
        return (Math.round(raw / 500.0) * 500L).coerceAtLeast(500L)
    }

    /** تنسيق مبلغ بالجنيه السوداني: 12,500 ج.س */
    fun formatSdg(amount: Long): String {
        val grouped = String.format(java.util.Locale.US, "%,d", amount)
        return "$grouped ج.س"
    }
}
