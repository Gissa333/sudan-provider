package com.waqas.sudanprovider

import com.waqas.sudanprovider.data.NotificationPermissionLogic
import com.waqas.sudanprovider.data.Order
import com.waqas.sudanprovider.data.OrderEventKind
import com.waqas.sudanprovider.data.OrderEventLogic
import com.waqas.sudanprovider.data.OrderStatus
import com.waqas.sudanprovider.data.ServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * اختبارات كشف أحداث الطلبات الواردة للإشعارات الإلزامية:
 * لا إشعار عند أول تحميل، ولا تكرار ببصمات الأحداث، ولا حدث
 * عند تغيّر موقع المندوب أو طابع التحديث وحدهما.
 */
class OrderEventsTest {

    private fun order(
        serverId: String,
        status: OrderStatus = OrderStatus.PENDING,
        customerName: String = "أحمد",
        courierId: String = "",
        courierName: String = "",
        courierLat: Double = 0.0,
        courierLng: Double = 0.0,
        updatedAt: Long = 1_000L,
        total: Long = 20_000L
    ): Order = Order(
        id = serverId,
        type = ServiceType.RESTAURANT,
        title = "طلب مطعم",
        lines = emptyList(),
        subtotal = total,
        deliveryFee = 0L,
        total = total,
        address = "الرياض",
        phone = "0912345678",
        notes = "",
        createdAt = 1_700_000_000_000L,
        status = status,
        serverId = serverId,
        customerName = customerName,
        providerId = "provider-1",
        updatedAt = updatedAt,
        courierId = courierId,
        courierName = courierName,
        courierLat = courierLat,
        courierLng = courierLng
    )

    @Test
    fun firstLoadNeverNotifies() {
        val current = listOf(
            order("o1"),
            order("o2", status = OrderStatus.READY, courierId = "c1", courierName = "خالد")
        )
        val events = OrderEventLogic.detect(
            previous = emptyList(),
            current = current,
            isFirstLoad = true
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun newOrderAfterBaselineIsOneEvent() {
        val previous = listOf(order("o1", status = OrderStatus.ACCEPTED))
        val current = listOf(order("o2", customerName = "سارة"), previous[0])
        val events = OrderEventLogic.detect(previous, current, isFirstLoad = false)
        assertEquals(1, events.size)
        assertEquals(OrderEventKind.NEW_ORDER, events[0].kind)
        assertEquals("o2", events[0].orderId)
        assertTrue(events[0].title.contains("جديد"))
        assertTrue(events[0].body.contains("سارة"))
    }

    @Test
    fun unchangedAndCourierMovementOnlyAreNotEvents() {
        val previous = listOf(
            order(
                "o1", status = OrderStatus.ON_THE_WAY,
                courierId = "c1", courierName = "خالد",
                courierLat = 15.5, courierLng = 32.5, updatedAt = 1_000L
            )
        )
        val current = listOf(
            order(
                "o1", status = OrderStatus.ON_THE_WAY,
                courierId = "c1", courierName = "خالد",
                courierLat = 15.6, courierLng = 32.6, updatedAt = 9_000L
            )
        )
        assertTrue(
            OrderEventLogic.detect(previous, current, isFirstLoad = false).isEmpty()
        )
    }

    @Test
    fun statusChangeIsAnEventWithFromAndTo() {
        val previous = listOf(order("o1", status = OrderStatus.READY))
        val current = listOf(order("o1", status = OrderStatus.PICKED_UP))
        val events = OrderEventLogic.detect(previous, current, isFirstLoad = false)
        assertEquals(1, events.size)
        assertEquals(OrderEventKind.STATUS_CHANGED, events[0].kind)
        assertEquals(OrderStatus.READY, events[0].fromStatus)
        assertEquals(OrderStatus.PICKED_UP, events[0].toStatus)
        assertTrue(events[0].body.contains(OrderStatus.PICKED_UP.label))
    }

    @Test
    fun deliveryIsItsOwnEventNotAlsoStatusChange() {
        val previous = listOf(order("o1", status = OrderStatus.ON_THE_WAY))
        val current = listOf(order("o1", status = OrderStatus.DELIVERED))
        val events = OrderEventLogic.detect(previous, current, isFirstLoad = false)
        assertEquals(1, events.size)
        assertEquals(OrderEventKind.DELIVERED, events[0].kind)
        assertTrue(events[0].title.contains("تسليم"))
    }

    @Test
    fun courierAssignmentAndReassignmentAreEvents() {
        val unassigned = listOf(order("o1", status = OrderStatus.READY))
        val assigned = listOf(
            order(
                "o1", status = OrderStatus.READY,
                courierId = "c1", courierName = "خالد"
            )
        )
        val first = OrderEventLogic.detect(unassigned, assigned, isFirstLoad = false)
        assertEquals(1, first.size)
        assertEquals(OrderEventKind.COURIER_ASSIGNED, first[0].kind)
        assertTrue(first[0].body.contains("خالد"))

        val reassigned = listOf(
            order(
                "o1", status = OrderStatus.READY,
                courierId = "c2", courierName = "عمر"
            )
        )
        val second = OrderEventLogic.detect(assigned, reassigned, isFirstLoad = false)
        assertEquals(1, second.size)
        assertEquals(OrderEventKind.COURIER_ASSIGNED, second[0].kind)
        assertTrue(second[0].fingerprint != first[0].fingerprint)
    }

    @Test
    fun courierIdAppearingBesideSameNameIsNotAssignment() {
        val previous = listOf(
            order("o1", status = OrderStatus.READY, courierName = "خالد")
        )
        val current = listOf(
            order(
                "o1", status = OrderStatus.READY,
                courierId = "c1", courierName = "خالد"
            )
        )
        assertTrue(
            OrderEventLogic.detect(previous, current, isFirstLoad = false).isEmpty()
        )
    }

    @Test
    fun statusAndCourierInSamePulseAreTwoEvents() {
        val previous = listOf(order("o1", status = OrderStatus.READY))
        val current = listOf(
            order(
                "o1", status = OrderStatus.PICKED_UP,
                courierId = "c1", courierName = "خالد"
            )
        )
        val events = OrderEventLogic.detect(previous, current, isFirstLoad = false)
        assertEquals(
            listOf(OrderEventKind.STATUS_CHANGED, OrderEventKind.COURIER_ASSIGNED),
            events.map { it.kind }
        )
    }

    @Test
    fun seenFingerprintsPreventRepeats() {
        val previous = listOf(order("o1", status = OrderStatus.ACCEPTED))
        val current = listOf(order("o2"), previous[0])
        val first = OrderEventLogic.detect(previous, current, isFirstLoad = false)
        assertEquals(1, first.size)

        // النبضة التالية بالقائمة نفسها: لا حدث أصلًا بالمقارنة.
        assertTrue(
            OrderEventLogic.detect(current, current, isFirstLoad = false).isEmpty()
        )
        // ولو عاد الطلب بعد اختفاء مؤقت، البصمة المحفوظة تمنع التكرار.
        val again = OrderEventLogic.detect(
            previous = previous,
            current = current,
            isFirstLoad = false,
            seenFingerprints = first.map { it.fingerprint }.toSet()
        )
        assertTrue(again.isEmpty())
    }

    @Test
    fun removedOrderIsNotAnEventAndOrderIsPreserved() {
        val previous = listOf(order("o1"), order("o2"))
        val current = listOf(order("o3"), order("o4"))
        val events = OrderEventLogic.detect(previous, current, isFirstLoad = false)
        assertEquals(listOf("o3", "o4"), events.map { it.orderId })
        assertTrue(events.all { it.kind == OrderEventKind.NEW_ORDER })
    }

    @Test
    fun fingerprintsAreStableAndDistinct() {
        val a = OrderEventLogic.fingerprint(
            OrderEventKind.STATUS_CHANGED, "o1",
            OrderStatus.READY, OrderStatus.PICKED_UP, ""
        )
        val b = OrderEventLogic.fingerprint(
            OrderEventKind.STATUS_CHANGED, "o1",
            OrderStatus.READY, OrderStatus.PICKED_UP, ""
        )
        val c = OrderEventLogic.fingerprint(
            OrderEventKind.STATUS_CHANGED, "o1",
            OrderStatus.PICKED_UP, OrderStatus.ON_THE_WAY, ""
        )
        assertEquals(a, b)
        assertTrue(a != c)
    }

    @Test
    fun notificationPermissionLogicBySdk() {
        // قبل أندرويد 13 لا إذن runtime، والإشعارات مفعّلة افتراضيًا.
        assertFalse(NotificationPermissionLogic.needsRuntimePermission(24))
        assertFalse(NotificationPermissionLogic.needsRuntimePermission(32))
        assertTrue(NotificationPermissionLogic.needsRuntimePermission(33))
        assertFalse(
            NotificationPermissionLogic.shouldRequestPermission(32, permissionGranted = false)
        )
        assertTrue(
            NotificationPermissionLogic.shouldRequestPermission(33, permissionGranted = false)
        )
        assertFalse(
            NotificationPermissionLogic.shouldRequestPermission(34, permissionGranted = true)
        )
        // التنبيه الثابت: عند الرفض على 33+، أو تعطيل الإشعارات بأي إصدار.
        assertTrue(
            NotificationPermissionLogic.shouldShowBanner(
                sdkInt = 33, permissionGranted = false, notificationsEnabled = true
            )
        )
        assertFalse(
            NotificationPermissionLogic.shouldShowBanner(
                sdkInt = 33, permissionGranted = true, notificationsEnabled = true
            )
        )
        assertTrue(
            NotificationPermissionLogic.shouldShowBanner(
                sdkInt = 24, permissionGranted = false, notificationsEnabled = false
            )
        )
        assertFalse(
            NotificationPermissionLogic.shouldShowBanner(
                sdkInt = 24, permissionGranted = false, notificationsEnabled = true
            )
        )
    }
}
