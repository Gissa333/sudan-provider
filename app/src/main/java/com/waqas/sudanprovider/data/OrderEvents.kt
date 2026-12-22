package com.waqas.sudanprovider.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** حدث مهم في طلب وارد يستحق إشعارًا إلزاميًا بصوت عالٍ. */
enum class OrderEventKind {
    /** طلب جديد ظهر في قائمة الطلبات الواردة بعد أول تحميل. */
    NEW_ORDER,

    /** تغيّرت حالة طلب معروف (قبول/تحضير/جاهزية/استلام/إلغاء...). */
    STATUS_CHANGED,

    /** أُسند مندوب إلى طلب، أو تبدّل المندوب المسند إليه. */
    COURIER_ASSIGNED,

    /** سُلّم الطلب للعميل؛ حدث مستقل لا يُدمج في تغيّر الحالة العام. */
    DELIVERED,

    /**
     * انتقل بروتوكول خدمة الطلب مرحلة دون تغيّر حالته العامة:
     * تأكيد العميل للاتفاق أو السعر أو البديل مثلًا.
     */
    PROTOCOL_CHANGED
}

/**
 * حدث واحد مكتشف من مقارنة قائمتين متتاليتين للطلبات الواردة.
 * [fingerprint] بصمة ثابتة للحدث نفسه: الحدث نفسه المكتشف مرتين
 * (نبضة تالية، تحميل يدوي، عودة طلب اختفى مؤقتًا) له البصمة
 * نفسها فلا يُشعَر به مرتين.
 */
data class OrderEvent(
    val kind: OrderEventKind,
    /** معرّف الطلب على الخادم، أو معرّفه المحلي عند غيابه. */
    val orderId: String,
    val customerName: String,
    val fromStatus: OrderStatus?,
    val toStatus: OrderStatus,
    val courierName: String = "",
    val courierId: String = "",
    val total: Long = 0L,
    /** مرحلتا البروتوكول قبل الانتقال وبعده بقيمتي الخادم. */
    val fromProtocolStage: String = "",
    val toProtocolStage: String = "",
    /** اسم مرحلة البروتوكول الجديدة كما يراه المقدم. */
    val protocolStageLabel: String = ""
) {
    val fingerprint: String
        get() = OrderEventLogic.fingerprint(
            kind = kind,
            orderId = orderId,
            fromStatus = fromStatus,
            toStatus = toStatus,
            courierIdentity = courierId.ifBlank { courierName },
            fromProtocolStage = fromProtocolStage,
            toProtocolStage = toProtocolStage
        )

    /** عنوان الإشعار المنبثق وإشعار ستار الهاتف. */
    val title: String
        get() = when (kind) {
            OrderEventKind.NEW_ORDER -> "طلب جديد وارد"
            OrderEventKind.STATUS_CHANGED -> "تغيّرت حالة طلب"
            OrderEventKind.COURIER_ASSIGNED -> "أُسند مندوب إلى طلب"
            OrderEventKind.DELIVERED -> "تم تسليم طلب"
            OrderEventKind.PROTOCOL_CHANGED -> "تغيّرت مرحلة طلب"
        }

    /** نص الإشعار: العميل والحالة أو المندوب بحسب نوع الحدث. */
    val body: String
        get() {
            val customer = customerName.ifBlank { "عميل" }
            return when (kind) {
                OrderEventKind.NEW_ORDER ->
                    "طلب جديد من $customer بانتظار قبولك."
                OrderEventKind.STATUS_CHANGED ->
                    "طلب $customer صار: ${toStatus.label}."
                OrderEventKind.COURIER_ASSIGNED -> {
                    val courier = courierName.ifBlank { "مندوب التوصيل" }
                    "المندوب $courier أُسند إلى طلب $customer."
                }
                OrderEventKind.DELIVERED ->
                    "سُلّم طلب $customer للعميل بنجاح."
                OrderEventKind.PROTOCOL_CHANGED ->
                    "طلب $customer صار: " +
                        protocolStageLabel.ifBlank { toProtocolStage } + "."
            }
        }
}

/**
 * منطق نقي لكشف أحداث الطلبات الواردة من التحديث الحي، قابل
 * للاختبار دون أندرويد. يقارن القائمة المعروضة فعلًا بالقائمة
 * الطازجة من الخادم، ولا يعدّ تغيّر موقع المندوب أو طابع
 * التحديث أو وصول صورة إثبات حدثًا يستحق إشعارًا صاخبًا.
 * انتقال مرحلة البروتوكول حدث إلزامي بالنغمة نفسها متى لم
 * يرافقه تغيّر حالة عامة يُشعَر به أصلًا، فلا إشعار مكرر.
 */
object OrderEventLogic {

    /**
     * يكشف الأحداث المهمة بين [previous] و[current]:
     * - [isFirstLoad]: أول تحميل ناجح من الخادم بعد الدخول لا
     *   يُشعِر بشيء، مهما احتوى من طلبات؛ هو خط الأساس فقط.
     * - طلب لم يكن في [previous]: حدث طلب جديد.
     * - طلب معروف تغيّرت حالته: حدث تغيّر حالة، إلا التسليم
     *   فحدثه مستقل ([OrderEventKind.DELIVERED]) ولا يرافقه
     *   حدث تغيّر حالة مكرر للانتقال نفسه.
     * - إسناد مندوب (من لا مندوب إلى مندوب، أو تبديل المندوب):
     *   حدث مستقل قد يرافق تغيّر الحالة في النبضة نفسها.
     * - اختفاء طلب من القائمة ليس حدثًا.
     * - أي حدث بصمته في [seenFingerprints] يُحذف، فلا تكرار.
     *
     * ترتيب الأحداث بترتيب الطلبات في [current] (الأحدث أولًا
     * كما يجلبها الخادم)، وداخل الطلب الواحد الحالة ثم المندوب.
     */
    fun detect(
        previous: List<Order>,
        current: List<Order>,
        isFirstLoad: Boolean,
        seenFingerprints: Set<String> = emptySet()
    ): List<OrderEvent> {
        if (isFirstLoad) return emptyList()
        val previousById = previous.associateBy { orderKey(it) }
        val events = mutableListOf<OrderEvent>()
        for (order in current) {
            val key = orderKey(order)
            val before = previousById[key]
            if (before == null) {
                events.add(
                    OrderEvent(
                        kind = OrderEventKind.NEW_ORDER,
                        orderId = key,
                        customerName = order.customerName,
                        fromStatus = null,
                        toStatus = order.status,
                        courierName = order.courierName,
                        courierId = order.courierId,
                        total = order.total
                    )
                )
                continue
            }
            if (before.status != order.status) {
                events.add(
                    OrderEvent(
                        kind = if (order.status == OrderStatus.DELIVERED) {
                            OrderEventKind.DELIVERED
                        } else {
                            OrderEventKind.STATUS_CHANGED
                        },
                        orderId = key,
                        customerName = order.customerName,
                        fromStatus = before.status,
                        toStatus = order.status,
                        courierName = order.courierName,
                        courierId = order.courierId,
                        total = order.total,
                        fromProtocolStage =
                            ProtocolLogic.effectiveStage(before).serverValue,
                        toProtocolStage =
                            ProtocolLogic.effectiveStage(order).serverValue,
                        protocolStageLabel = ProtocolLogic.stageLabel(order)
                    )
                )
            } else if (
                ProtocolLogic.effectiveStage(before) !=
                ProtocolLogic.effectiveStage(order)
            ) {
                // انتقال بروتوكول بلا تغيّر حالة: تأكيد العميل
                // للاتفاق أو السعر أو البديل. إشعار إلزامي بالنغمة.
                events.add(
                    OrderEvent(
                        kind = OrderEventKind.PROTOCOL_CHANGED,
                        orderId = key,
                        customerName = order.customerName,
                        fromStatus = before.status,
                        toStatus = order.status,
                        courierName = order.courierName,
                        courierId = order.courierId,
                        total = order.total,
                        fromProtocolStage =
                            ProtocolLogic.effectiveStage(before).serverValue,
                        toProtocolStage =
                            ProtocolLogic.effectiveStage(order).serverValue,
                        protocolStageLabel = ProtocolLogic.stageLabel(order)
                    )
                )
            }
            if (isCourierAssignment(before, order)) {
                events.add(
                    OrderEvent(
                        kind = OrderEventKind.COURIER_ASSIGNED,
                        orderId = key,
                        customerName = order.customerName,
                        fromStatus = before.status,
                        toStatus = order.status,
                        courierName = order.courierName,
                        courierId = order.courierId,
                        total = order.total
                    )
                )
            }
        }
        return events.filter { it.fingerprint !in seenFingerprints }
    }

    /** مفتاح مقارنة الطلب: معرّف الخادم، أو المحلي عند غيابه. */
    fun orderKey(order: Order): String =
        order.serverId.ifBlank { order.id }

    /** هوية المندوب لبصمة الحدث: معرّفه إن وُجد وإلا اسمه. */
    fun courierIdentity(order: Order): String =
        order.courierId.ifBlank { order.courierName }.trim()

    /**
     * هل حدث إسناد مندوب بين نسختي الطلب؟ من لا مندوب إلى
     * مندوب، أو تبديل معرّف المندوب، أو تبديل اسمه عند غياب
     * المعرّفات. ظهور المعرّف وحده بجانب الاسم نفسه ليس
     * إسنادًا جديدًا، فلا إنذار كاذب عند اكتمال البيانات.
     */
    fun isCourierAssignment(before: Order, now: Order): Boolean {
        if (courierIdentity(now).isBlank()) return false
        if (courierIdentity(before).isBlank()) return true
        if (before.courierId.isNotBlank() && now.courierId.isNotBlank()) {
            return before.courierId.trim() != now.courierId.trim()
        }
        if (before.courierName.isNotBlank() && now.courierName.isNotBlank()) {
            return before.courierName.trim() != now.courierName.trim()
        }
        return false
    }

    /**
     * بصمة حدث بعينه. إسناد المندوب يميّزه المندوب الجديد،
     * وتغيّر الحالة يميّزه الانتقال من حالة إلى حالة، والطلب
     * الجديد يميّزه معرّف الطلب وحده فلا يتكرر ولو تغيّرت
     * حالته لاحقًا (ذلك حدث حالة منفصل).
     */
    fun fingerprint(
        kind: OrderEventKind,
        orderId: String,
        fromStatus: OrderStatus?,
        toStatus: OrderStatus,
        courierIdentity: String,
        fromProtocolStage: String = "",
        toProtocolStage: String = ""
    ): String = when (kind) {
        OrderEventKind.NEW_ORDER -> "new|$orderId"
        OrderEventKind.STATUS_CHANGED ->
            "status|$orderId|${fromStatus?.serverValue ?: ""}->${toStatus.serverValue}"
        OrderEventKind.DELIVERED ->
            "delivered|$orderId|${fromStatus?.serverValue ?: ""}->${toStatus.serverValue}"
        OrderEventKind.COURIER_ASSIGNED ->
            "courier|$orderId|${courierIdentity.trim()}"
        OrderEventKind.PROTOCOL_CHANGED ->
            "protocol|$orderId|${fromProtocolStage.trim()}->${toProtocolStage.trim()}"
    }
}

/**
 * منطق نقي لإذن الإشعارات: الإذن runtime لازم من أندرويد 13
 * (API 33) فقط، وقبلها إشعارات التطبيق مفعّلة افتراضيًا ما لم
 * يعطّلها المستخدم من إعدادات النظام. لا مفتاح إيقاف داخل
 * التطبيق؛ التنبيه الثابت يظهر متى تعذّر وصول الإشعارات.
 */
object NotificationPermissionLogic {

    /** أول API يطلب إذن POST_NOTIFICATIONS وقت التشغيل. */
    const val RUNTIME_PERMISSION_SDK = 33

    fun needsRuntimePermission(sdkInt: Int): Boolean =
        sdkInt >= RUNTIME_PERMISSION_SDK

    /** هل يجب طلب الإذن الآن؟ فقط على API 33+ وإن لم يُمنح. */
    fun shouldRequestPermission(sdkInt: Int, permissionGranted: Boolean): Boolean =
        needsRuntimePermission(sdkInt) && !permissionGranted

    /**
     * هل يظهر التنبيه الثابت في الشاشة؟ متى كانت إشعارات
     * التطبيق معطلة في النظام، أو الإذن غير ممنوح على API 33+.
     */
    fun shouldShowBanner(
        sdkInt: Int,
        permissionGranted: Boolean,
        notificationsEnabled: Boolean
    ): Boolean =
        !notificationsEnabled ||
            (needsRuntimePermission(sdkInt) && !permissionGranted)
}
