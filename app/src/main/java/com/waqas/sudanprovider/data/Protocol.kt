package com.waqas.sudanprovider.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * مرحلة البروتوكول الخاص بكل خدمة داخل الطلب الموحد نفسه
 * (`orders.protocolStage`). القيم المكتوبة على الخادم هي
 * [serverValue] حرفيًا، ولكل خدمة مراحلها وأزرارها فقط:
 * ترحيل المدارس اتفاق ثم رحلة، والصيدلية فحص توفر وسعر وبديل،
 * والبقالة فحص توفر واستبدال، والمطعم كما كان.
 */
enum class ProtocolStage(val serverValue: String, val label: String) {
    REQUESTED("requested", "طلب جديد بانتظار الرد"),
    AGREEMENT_OFFERED("agreement_offered", "عُرض الاتفاق على العميل"),
    AGREEMENT_ACTIVE("agreement_active", "الاتفاق مفعّل"),
    TRIP_READY("trip_ready", "رحلة اليوم جاهزة"),
    TRIP_PICKED_UP("trip_picked_up", "استُلم الطالب"),
    TRIP_DELIVERED("trip_delivered", "وُصّل الطالب"),
    RETURNING("returning", "رحلة العودة"),
    COMPLETED("completed", "اكتملت الرحلة"),
    CANCELLED("cancelled", "ملغي"),
    AVAILABILITY_CHECK("availability_check", "فحص التوفر"),
    PRICE_CONFIRMED("price_confirmed", "أكّد العميل السعر النهائي"),
    SUBSTITUTION_OFFERED("substitution_offered", "عُرض بديل على العميل"),
    SUBSTITUTION_APPROVED("substitution_approved", "وافق العميل على البديل"),
    PREPARING("preparing", "قيد التحضير"),
    READY("ready", "جاهز للاستلام"),
    PICKED_UP("picked_up", "استلمه المندوب"),
    ON_THE_WAY("on_the_way", "في الطريق"),
    DELIVERED("delivered", "تم التسليم");

    companion object {
        fun fromServer(value: String?): ProtocolStage? =
            values().firstOrNull { it.serverValue == value?.trim()?.lowercase() }
    }
}

/** نوع اتفاق ترحيل المدارس كما يُكتب في `agreementType`. */
enum class AgreementType(val serverValue: String, val label: String) {
    DAILY("daily", "يومي"),
    WEEKLY("weekly", "أسبوعي"),
    MONTHLY("monthly", "شهري");

    companion object {
        fun fromServer(value: String?): AgreementType? =
            values().firstOrNull { it.serverValue == value?.trim()?.lowercase() }
    }
}

/**
 * قسم طلبات منفصل لكل خدمة في شاشة الطلبات. الأقسام الأربعة
 * الأساسية دائمًا موجودة، وقسم «أخرى» يظهر فقط إن وُجدت طلبات
 * خدمة أخرى أو كانت خدمة المقدم نفسه أخرى، حتى لا يختفي طلب.
 */
enum class OrderSection(val serverValue: String, val label: String) {
    RESTAURANT("restaurant", "مطاعم"),
    GROCERY("grocery", "بقالة"),
    PHARMACY("pharmacy", "صيدلية"),
    SCHOOL_TRANSPORT("school_transport", "ترحيل مدارس"),
    OTHER("other", "أخرى");

    companion object {
        /** الأقسام الأربعة المطلوبة دائمًا، بترتيب عرضها. */
        val mainSections: List<OrderSection> = listOf(
            RESTAURANT, GROCERY, PHARMACY, SCHOOL_TRANSPORT
        )

        fun fromServer(value: String?): OrderSection? =
            values().firstOrNull { it.serverValue == value?.trim()?.lowercase() }
    }
}

/** إجراء يستطيع المقدم تنفيذه على طلب بحسب قسمه ومرحلته. */
enum class ProviderProtocolAction {
    ACCEPT,
    PREPARE,
    READY,
    OFFER_AGREEMENT,
    TRIP_READY,
    CONFIRM_PHARMACY,
    CONFIRM_GROCERY_AVAILABLE,
    OFFER_GROCERY_SUBSTITUTE,
    CANCEL
}

/** زر إجراء واحد: نوعه واسمه، وهل يفتح نموذج إدخال قبل التنفيذ. */
data class ProtocolActionSpec(
    val action: ProviderProtocolAction,
    val label: String,
    val needsForm: Boolean = false
)

/** مرحلة واحدة في خط بروتوكول قسم الطلب كما تُعرض في التفاصيل. */
data class ProtocolStageView(
    val stage: ProtocolStage,
    val label: String,
    val reached: Boolean,
    val current: Boolean
)

/**
 * منطق نقي لبروتوكولات الخدمات عند مقدم الخدمة، قابل للاختبار
 * دون أندرويد: تصنيف الطلب في قسمه، مرحلته الفعلية، أزراره،
 * خط مراحله، والتحقق من مدخلات الاتفاق والوقت والتاريخ.
 */
object ProtocolLogic {

    private val validServiceTypes = setOf(
        "restaurant", "grocery", "pharmacy", "school_transport", "other"
    )

    /**
     * نوع خدمة الطلب الفعلي: `serviceType` إن كان صالحًا، وإلا
     * `providerType` (طلبات قبل البروتوكول)، وإلا نوع العرض
     * المحلي، وإلا «other». بهذا لا يضيع أي طلب قديم من قسمه.
     */
    fun effectiveServiceType(order: Order): String {
        val serviceType = order.serviceType.trim().lowercase()
        if (serviceType in validServiceTypes) return serviceType
        val providerType = order.providerType.trim().lowercase()
        if (providerType in validServiceTypes) return providerType
        return when (order.type) {
            ServiceType.RESTAURANT -> "restaurant"
            ServiceType.GROCERY -> "grocery"
            ServiceType.PHARMACY -> "pharmacy"
            else -> "other"
        }
    }

    /** قسم الطلب في تبويبات الطلبات المنفصلة. */
    fun sectionOf(order: Order): OrderSection =
        OrderSection.fromServer(effectiveServiceType(order)) ?: OrderSection.OTHER

    /** طلبات قسم واحد فقط، بترتيبها كما وردت. */
    fun ordersInSection(orders: List<Order>, section: OrderSection): List<Order> =
        orders.filter { sectionOf(it) == section }

    /**
     * مرحلة البروتوكول الفعلية: `protocolStage` إن كانت صالحة،
     * مع تقديم حالة الطلب العامة عند مراحل التوصيل والإلغاء
     * والتسليم إن تأخرت المرحلة عنها (إلا مراحل رحلة الترحيل
     * الأدق). عند غياب المرحلة (طلبات قديمة) تُشتق من الحالة
     * ونوع الخدمة حتى تبقى الأزرار صحيحة.
     */
    fun effectiveStage(order: Order): ProtocolStage {
        val parsed = ProtocolStage.fromServer(order.protocolStage)
        if (parsed != null) {
            return when (order.status) {
                OrderStatus.CANCELLED ->
                    if (parsed == ProtocolStage.COMPLETED) parsed
                    else ProtocolStage.CANCELLED
                OrderStatus.DELIVERED -> when (parsed) {
                    ProtocolStage.TRIP_DELIVERED,
                    ProtocolStage.RETURNING,
                    ProtocolStage.COMPLETED -> parsed
                    else -> ProtocolStage.DELIVERED
                }
                OrderStatus.PICKED_UP ->
                    if (parsed == ProtocolStage.TRIP_PICKED_UP) parsed
                    else ProtocolStage.PICKED_UP
                OrderStatus.ON_THE_WAY ->
                    if (parsed == ProtocolStage.RETURNING ||
                        parsed == ProtocolStage.TRIP_PICKED_UP
                    ) {
                        parsed
                    } else {
                        ProtocolStage.ON_THE_WAY
                    }
                else -> parsed
            }
        }
        val section = sectionOf(order)
        return when (order.status) {
            OrderStatus.PENDING -> when (section) {
                OrderSection.PHARMACY, OrderSection.GROCERY ->
                    ProtocolStage.AVAILABILITY_CHECK
                else -> ProtocolStage.REQUESTED
            }
            OrderStatus.ACCEPTED -> when (section) {
                OrderSection.SCHOOL_TRANSPORT -> ProtocolStage.AGREEMENT_OFFERED
                OrderSection.PHARMACY -> ProtocolStage.PRICE_CONFIRMED
                OrderSection.GROCERY -> ProtocolStage.SUBSTITUTION_APPROVED
                else -> ProtocolStage.REQUESTED
            }
            OrderStatus.PREPARING -> ProtocolStage.PREPARING
            OrderStatus.READY ->
                if (section == OrderSection.SCHOOL_TRANSPORT) {
                    ProtocolStage.TRIP_READY
                } else {
                    ProtocolStage.READY
                }
            OrderStatus.PICKED_UP -> ProtocolStage.PICKED_UP
            OrderStatus.ON_THE_WAY -> ProtocolStage.ON_THE_WAY
            OrderStatus.DELIVERED -> ProtocolStage.DELIVERED
            OrderStatus.CANCELLED -> ProtocolStage.CANCELLED
        }
    }

    /**
     * اسم المرحلة كما يراه المقدم، مع توضيح الانتظار حيث المرحلة
     * وحدها لا تكفي: صيدلية أكّدت السعر بلا بديل تبقى
     * `availability_check` لكنها بانتظار تأكيد العميل للسعر.
     */
    fun stageLabel(order: Order): String {
        val stage = effectiveStage(order)
        val section = sectionOf(order)
        return when {
            section == OrderSection.PHARMACY &&
                stage == ProtocolStage.AVAILABILITY_CHECK &&
                order.confirmedPrice > 0L && order.substituteNote.isBlank() ->
                "بانتظار تأكيد العميل للسعر النهائي"
            section == OrderSection.PHARMACY &&
                stage == ProtocolStage.SUBSTITUTION_OFFERED ->
                "بانتظار موافقة العميل على البديل والسعر"
            section == OrderSection.GROCERY &&
                stage == ProtocolStage.SUBSTITUTION_OFFERED ->
                "بانتظار موافقة العميل على الاستبدال"
            section == OrderSection.SCHOOL_TRANSPORT &&
                stage == ProtocolStage.AGREEMENT_OFFERED ->
                "بانتظار تأكيد العميل للاتفاق"
            (section == OrderSection.RESTAURANT || section == OrderSection.OTHER) &&
                stage == ProtocolStage.REQUESTED &&
                order.status == OrderStatus.ACCEPTED ->
                "قبله المقدم — بانتظار التحضير"
            else -> stage.label
        }
    }

    /** هل الكرة الآن عند العميل (تأكيد اتفاق أو سعر أو بديل)؟ */
    fun isWaitingCustomer(order: Order): Boolean {
        val stage = effectiveStage(order)
        return stage == ProtocolStage.AGREEMENT_OFFERED ||
            stage == ProtocolStage.SUBSTITUTION_OFFERED ||
            (sectionOf(order) == OrderSection.PHARMACY &&
                stage == ProtocolStage.AVAILABILITY_CHECK &&
                order.confirmedPrice > 0L && order.substituteNote.isBlank())
    }

    /**
     * أزرار المقدم لهذا الطلب وحده، بحسب قسمه ومرحلته فقط:
     * - ترحيل: عرض اتفاق أو رفض قبل الاتفاق، ثم «رحلة اليوم
     *   جاهزة» بعد تفعيل العميل للاتفاق، ولا شيء بعدها.
     * - صيدلية: تأكيد التوفر والسعر والبديل، ثم تحضير بعد
     *   تأكيد العميل، ثم جاهز.
     * - بقالة: تأكيد توفر الكل وبدء التحضير، أو عرض استبدال
     *   بانتظار موافقة العميل، ثم تحضير وجاهز.
     * - مطعم وأخرى: قبول ثم تحضير ثم جاهز كما كان.
     * الإلغاء قبل الجاهزية، وللترحيل قبل الاتفاق فقط.
     */
    fun actions(order: Order): List<ProtocolActionSpec> {
        if (order.status == OrderStatus.CANCELLED ||
            order.status == OrderStatus.DELIVERED ||
            order.status == OrderStatus.PICKED_UP ||
            order.status == OrderStatus.ON_THE_WAY
        ) {
            return emptyList()
        }
        val stage = effectiveStage(order)
        val cancel = ProtocolActionSpec(
            ProviderProtocolAction.CANCEL,
            if (sectionOf(order) == OrderSection.SCHOOL_TRANSPORT) {
                "رفض الطلب"
            } else {
                "إلغاء الطلب"
            }
        )
        return when (sectionOf(order)) {
            OrderSection.SCHOOL_TRANSPORT -> when (stage) {
                ProtocolStage.REQUESTED -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.OFFER_AGREEMENT,
                        "عرض اتفاق الترحيل",
                        needsForm = true
                    ),
                    cancel
                )
                ProtocolStage.AGREEMENT_ACTIVE -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.TRIP_READY,
                        "رحلة اليوم جاهزة"
                    )
                )
                else -> emptyList()
            }
            OrderSection.PHARMACY -> when (stage) {
                ProtocolStage.AVAILABILITY_CHECK, ProtocolStage.REQUESTED -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.CONFIRM_PHARMACY,
                        if (order.confirmedPrice > 0L) {
                            "تعديل تأكيد التوفر والسعر"
                        } else {
                            "تأكيد التوفر والسعر النهائي"
                        },
                        needsForm = true
                    ),
                    cancel
                )
                ProtocolStage.SUBSTITUTION_OFFERED -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.CONFIRM_PHARMACY,
                        "تعديل عرض البديل والسعر",
                        needsForm = true
                    ),
                    cancel
                )
                ProtocolStage.PRICE_CONFIRMED,
                ProtocolStage.SUBSTITUTION_APPROVED -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.PREPARE, "بدء التحضير"
                    ),
                    cancel
                )
                ProtocolStage.PREPARING -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.READY, "جاهز للاستلام"
                    ),
                    cancel
                )
                else -> emptyList()
            }
            OrderSection.GROCERY -> when (stage) {
                ProtocolStage.AVAILABILITY_CHECK, ProtocolStage.REQUESTED -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.CONFIRM_GROCERY_AVAILABLE,
                        "تأكيد توفر كل الأصناف وبدء التحضير"
                    ),
                    ProtocolActionSpec(
                        ProviderProtocolAction.OFFER_GROCERY_SUBSTITUTE,
                        "عرض استبدال صنف غير متوفر",
                        needsForm = true
                    ),
                    cancel
                )
                ProtocolStage.SUBSTITUTION_OFFERED -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.OFFER_GROCERY_SUBSTITUTE,
                        "تعديل عرض الاستبدال",
                        needsForm = true
                    ),
                    cancel
                )
                ProtocolStage.SUBSTITUTION_APPROVED,
                ProtocolStage.PRICE_CONFIRMED -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.PREPARE, "بدء التحضير"
                    ),
                    cancel
                )
                ProtocolStage.PREPARING -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.READY, "جاهز للاستلام"
                    ),
                    cancel
                )
                else -> emptyList()
            }
            OrderSection.RESTAURANT, OrderSection.OTHER -> when (order.status) {
                OrderStatus.PENDING -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.ACCEPT, "قبول الطلب"
                    ),
                    cancel
                )
                OrderStatus.ACCEPTED -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.PREPARE, "بدء التحضير"
                    ),
                    cancel
                )
                OrderStatus.PREPARING -> listOf(
                    ProtocolActionSpec(
                        ProviderProtocolAction.READY, "جاهز للاستلام"
                    ),
                    cancel
                )
                else -> emptyList()
            }
        }
    }

    /** الزر الأساسي في بطاقة الطلب: أول إجراء غير الإلغاء. */
    fun primaryAction(order: Order): ProtocolActionSpec? =
        actions(order).firstOrNull { it.action != ProviderProtocolAction.CANCEL }

    fun canCancel(order: Order): Boolean =
        actions(order).any { it.action == ProviderProtocolAction.CANCEL }

    /**
     * هل يحتاج الطلب إجراء المقدم الآن فعلًا؟ الانتظار عند
     * العميل وتعديل عرض معروض لا يُحسبان احتياجًا عاجلًا.
     */
    fun needsAction(order: Order): Boolean {
        if (isWaitingCustomer(order)) return false
        val stage = effectiveStage(order)
        return when (sectionOf(order)) {
            OrderSection.SCHOOL_TRANSPORT ->
                stage == ProtocolStage.REQUESTED ||
                    stage == ProtocolStage.AGREEMENT_ACTIVE
            OrderSection.PHARMACY, OrderSection.GROCERY ->
                stage == ProtocolStage.AVAILABILITY_CHECK ||
                    stage == ProtocolStage.REQUESTED ||
                    stage == ProtocolStage.PRICE_CONFIRMED ||
                    stage == ProtocolStage.SUBSTITUTION_APPROVED ||
                    stage == ProtocolStage.PREPARING
            OrderSection.RESTAURANT, OrderSection.OTHER ->
                order.status == OrderStatus.PENDING ||
                    order.status == OrderStatus.ACCEPTED ||
                    order.status == OrderStatus.PREPARING
        }
    }

    /** مراحل خط البروتوكول لقسم الطلب، بترتيب حدوثها. */
    fun stageSequence(order: Order): List<ProtocolStageView> {
        val sequence = when (sectionOf(order)) {
            OrderSection.SCHOOL_TRANSPORT -> listOf(
                ProtocolStage.REQUESTED,
                ProtocolStage.AGREEMENT_OFFERED,
                ProtocolStage.AGREEMENT_ACTIVE,
                ProtocolStage.TRIP_READY,
                ProtocolStage.TRIP_PICKED_UP,
                ProtocolStage.TRIP_DELIVERED,
                ProtocolStage.RETURNING,
                ProtocolStage.COMPLETED
            )
            OrderSection.PHARMACY -> listOf(
                ProtocolStage.AVAILABILITY_CHECK,
                ProtocolStage.SUBSTITUTION_OFFERED,
                ProtocolStage.PRICE_CONFIRMED,
                ProtocolStage.PREPARING,
                ProtocolStage.READY,
                ProtocolStage.PICKED_UP,
                ProtocolStage.ON_THE_WAY,
                ProtocolStage.DELIVERED
            )
            OrderSection.GROCERY -> listOf(
                ProtocolStage.AVAILABILITY_CHECK,
                ProtocolStage.SUBSTITUTION_OFFERED,
                ProtocolStage.SUBSTITUTION_APPROVED,
                ProtocolStage.PREPARING,
                ProtocolStage.READY,
                ProtocolStage.PICKED_UP,
                ProtocolStage.ON_THE_WAY,
                ProtocolStage.DELIVERED
            )
            OrderSection.RESTAURANT, OrderSection.OTHER -> listOf(
                ProtocolStage.REQUESTED,
                ProtocolStage.PREPARING,
                ProtocolStage.READY,
                ProtocolStage.PICKED_UP,
                ProtocolStage.ON_THE_WAY,
                ProtocolStage.DELIVERED
            )
        }
        val current = sequenceIndexOf(order, sequence)
        if (effectiveStage(order) == ProtocolStage.CANCELLED) return emptyList()
        return sequence.mapIndexed { index, stage ->
            ProtocolStageView(
                stage = stage,
                label = when {
                    sectionOf(order) == OrderSection.PHARMACY &&
                        stage == ProtocolStage.SUBSTITUTION_OFFERED ->
                        "عرض البديل إن وُجد"
                    sectionOf(order) == OrderSection.PHARMACY &&
                        stage == ProtocolStage.PRICE_CONFIRMED ->
                        "تأكيد العميل للسعر أو البديل"
                    else -> stage.label
                },
                reached = current >= 0 && index <= current,
                current = index == current
            )
        }
    }

    /** موضع مرحلة الطلب الحالية داخل خط قسمه، مع معادلات المراحل. */
    private fun sequenceIndexOf(order: Order, sequence: List<ProtocolStage>): Int {
        val stage = effectiveStage(order)
        val direct = sequence.indexOf(stage)
        if (direct >= 0) return direct
        val alias = when (stage) {
            ProtocolStage.REQUESTED -> ProtocolStage.AVAILABILITY_CHECK
            ProtocolStage.SUBSTITUTION_APPROVED -> ProtocolStage.PRICE_CONFIRMED
            ProtocolStage.PRICE_CONFIRMED -> ProtocolStage.SUBSTITUTION_APPROVED
            ProtocolStage.DELIVERED -> ProtocolStage.TRIP_DELIVERED
            ProtocolStage.PICKED_UP -> ProtocolStage.TRIP_PICKED_UP
            ProtocolStage.READY -> ProtocolStage.TRIP_READY
            else -> stage
        }
        return sequence.indexOf(alias)
    }

    // ---------- التحقق من مدخلات الاتفاق ----------

    private val TIME_PATTERN = Regex("""^([01]?\d|2[0-3]):([0-5]\d)$""")

    /** يوحّد وقتًا مثل 6:30 إلى 06:30، أو null إن لم يكن وقتًا صالحًا. */
    fun normalizeTime(text: String): String? {
        val match = TIME_PATTERN.matchEntire(text.trim()) ?: return null
        val hour = match.groupValues[1].toInt()
        return hour.toString().padStart(2, '0') + ":" + match.groupValues[2]
    }

    /** تاريخ إدخال yyyy/MM/dd أو yyyy-MM-dd إلى millis، أو null. */
    fun parseDateToMillis(text: String): Long? {
        val cleaned = text.trim().replace('-', '/')
        val format = SimpleDateFormat("yyyy/MM/dd", Locale.US).apply {
            isLenient = false
        }
        return try {
            val parsed = format.parse(cleaned) ?: return null
            // إعادة التنسيق تمنع قبول تاريخ ناقص أو زائد الحروف.
            if (format.format(parsed) != cleaned) null else parsed.time
        } catch (e: Exception) {
            null
        }
    }

    /** millis إلى تاريخ إدخال yyyy/MM/dd. */
    fun formatDateInput(millis: Long): String =
        SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(millis))

    /**
     * يتحقق من عرض اتفاق الترحيل قبل إرساله؛ يعيد رسالة خطأ
     * عربية أو null إن كان العرض كاملًا صالحًا.
     */
    fun validateAgreement(
        agreementType: AgreementType?,
        agreementPrice: Long?,
        agreementStart: Long?,
        agreementEnd: Long?,
        pickupTime: String,
        returnTime: String,
        driverName: String
    ): String? = when {
        agreementType == null -> "اختر نوع الاتفاق: يومي أو أسبوعي أو شهري."
        agreementPrice == null || agreementPrice <= 0L ->
            "اكتب سعر فترة الاتفاق بالجنيه، رقمًا أكبر من صفر."
        agreementStart == null ->
            "اكتب تاريخ بداية الاتفاق بصيغة سنة/شهر/يوم مثل 2026/12/23."
        agreementEnd == null ->
            "اكتب تاريخ نهاية الاتفاق بصيغة سنة/شهر/يوم مثل 2027/01/22."
        agreementEnd < agreementStart ->
            "تاريخ نهاية الاتفاق قبل بدايته؛ صحّح التاريخين."
        normalizeTime(pickupTime) == null ->
            "اكتب وقت الاستلام بصيغة ساعة:دقيقة مثل 06:30."
        normalizeTime(returnTime) == null ->
            "اكتب وقت العودة بصيغة ساعة:دقيقة مثل 14:00."
        driverName.isBlank() -> "اكتب اسم سائق الترحيل."
        else -> null
    }
}
