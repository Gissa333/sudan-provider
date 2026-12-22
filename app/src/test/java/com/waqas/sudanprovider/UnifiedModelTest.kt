package com.waqas.sudanprovider

import com.waqas.sudanprovider.data.Cart
import com.waqas.sudanprovider.data.GeoPoint
import com.waqas.sudanprovider.data.MapProjection
import com.waqas.sudanprovider.data.Order
import com.waqas.sudanprovider.data.OrderLine
import com.waqas.sudanprovider.data.OrderLogic
import com.waqas.sudanprovider.data.OrderStatus
import com.waqas.sudanprovider.data.Provider
import com.waqas.sudanprovider.data.ProviderProduct
import com.waqas.sudanprovider.data.ProviderType
import com.waqas.sudanprovider.data.ServiceType
import com.waqas.sudanprovider.net.FirestoreJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** اختبارات النموذج الموحد v1.2.0: الحالات، التتبع، المقدم، الخريطة. */
class UnifiedModelTest {

    @Test
    fun newStatusesParseAndWriteServerValues() {
        assertEquals(OrderStatus.PENDING, OrderStatus.fromServer("pending"))
        assertEquals(OrderStatus.ACCEPTED, OrderStatus.fromServer("accepted"))
        assertEquals(OrderStatus.PREPARING, OrderStatus.fromServer("preparing"))
        assertEquals(OrderStatus.READY, OrderStatus.fromServer("ready"))
        assertEquals(OrderStatus.PICKED_UP, OrderStatus.fromServer("picked_up"))
        assertEquals(OrderStatus.ON_THE_WAY, OrderStatus.fromServer("on_the_way"))
        assertEquals(OrderStatus.DELIVERED, OrderStatus.fromServer("delivered"))
        assertEquals(OrderStatus.CANCELLED, OrderStatus.fromServer("cancelled"))
        assertEquals("on_the_way", OrderStatus.ON_THE_WAY.serverValue)
        assertEquals("picked_up", OrderStatus.PICKED_UP.serverValue)
    }

    @Test
    fun legacyStatusesConvertOnRead() {
        // حالات v1.1.0 والتجريبية تبقى مقروءة ومعروضة.
        assertEquals(OrderStatus.PENDING, OrderStatus.fromServer("REVIEW"))
        assertEquals(OrderStatus.PREPARING, OrderStatus.fromServer("PREPARING"))
        assertEquals(OrderStatus.ON_THE_WAY, OrderStatus.fromServer("ON_WAY"))
        assertEquals(OrderStatus.DELIVERED, OrderStatus.fromServer("DELIVERED"))
        assertEquals(OrderStatus.CANCELLED, OrderStatus.fromServer("CANCELLED"))
        assertEquals(OrderStatus.PENDING, OrderStatus.fromServer(null))
        assertEquals(OrderStatus.PENDING, OrderStatus.fromServer("شيء آخر"))
    }

    private fun realOrder(status: OrderStatus): Order = Order(
        id = "ORD-1",
        type = ServiceType.RESTAURANT,
        title = "مطعم فول النيل",
        lines = listOf(OrderLine("صحن فول مخصوص", 2, 2_500)),
        subtotal = 5_000,
        deliveryFee = 1_500,
        total = 6_500,
        address = "الخرطوم — الرياض، شارع المشتل",
        phone = "0912345678",
        notes = "",
        createdAt = 1_700_000_000_000L,
        status = status,
        serverId = "doc-1",
        customerName = "وقاص",
        customerDistrict = "الخرطوم — الرياض",
        customerLat = 15.5800,
        customerLng = 32.5400,
        providerId = "provider-uid-1",
        providerName = "مطعم فول النيل",
        providerType = "restaurant",
        providerDistrict = "أم درمان — بيت المال",
        providerAddress = "شارع الموردة",
        providerPhone = "0911111111",
        providerLat = 15.6200,
        providerLng = 32.4800,
        itemsText = "2 × صحن فول مخصوص — 5000",
        updatedAt = 1_700_000_100_000L,
        acceptedAt = 1_700_000_060_000L,
        preparingAt = 1_700_000_120_000L,
        readyAt = 1_700_000_600_000L,
        courierId = "courier-uid-1",
        courierName = "محمد المندوب",
        courierPhone = "0922222222",
        courierLat = 15.6000,
        courierLng = 32.5100,
        courierUpdatedAt = 1_700_000_700_000L
    )

    @Test
    fun trackingStagesReachCurrentWithTimes() {
        val order = realOrder(OrderStatus.READY)
        val stages = OrderLogic.trackingStages(order, now = order.createdAt)
        assertEquals(7, stages.size)
        assertEquals(
            listOf(
                "استلام الطلب", "قبول المقدم", "التحضير", "جاهز",
                "استلام المندوب", "في الطريق", "تم التسليم"
            ),
            stages.map { it.label }
        )
        assertTrue(stages.take(4).all { it.reached })
        assertFalse(stages.drop(4).any { it.reached })
        assertEquals(OrderStatus.READY, stages.single { it.current }.status)
        assertEquals(order.createdAt, stages[0].atMillis)
        assertEquals(order.acceptedAt, stages[1].atMillis)
        assertEquals(order.readyAt, stages[3].atMillis)
        assertEquals(0L, stages[4].atMillis)
    }

    @Test
    fun ordersFingerprintStableForIdenticalData() {
        val orders = listOf(realOrder(OrderStatus.PENDING))
        val sameData = listOf(realOrder(OrderStatus.PENDING))
        assertEquals(
            OrderLogic.ordersFingerprint(orders),
            OrderLogic.ordersFingerprint(sameData)
        )
        assertEquals(
            OrderLogic.ordersFingerprint(emptyList()),
            OrderLogic.ordersFingerprint(emptyList())
        )
    }

    @Test
    fun ordersFingerprintChangesWithAnyDisplayedData() {
        val base = listOf(realOrder(OrderStatus.PENDING))
        val fingerprint = OrderLogic.ordersFingerprint(base)
        // تغير الحالة أو موقع المندوب أو وصول طلب جديد: كلها تغير فعلي.
        assertNotEquals(
            fingerprint,
            OrderLogic.ordersFingerprint(listOf(realOrder(OrderStatus.ACCEPTED)))
        )
        assertNotEquals(
            fingerprint,
            OrderLogic.ordersFingerprint(
                listOf(realOrder(OrderStatus.PENDING).apply { courierLat = 15.61 })
            )
        )
        assertNotEquals(
            fingerprint,
            OrderLogic.ordersFingerprint(
                base + realOrder(OrderStatus.PENDING).copy(serverId = "doc-2")
            )
        )
        // وصول صورة إثبات الاستلام تغير فعلي يعيد رسم التفاصيل.
        assertNotEquals(
            fingerprint,
            OrderLogic.ordersFingerprint(
                listOf(
                    realOrder(OrderStatus.PENDING).apply {
                        pickupPhoto = "/9j/4AAQSkZJRg=="
                        pickupPhotoAt = 1_700_000_800_000L
                    }
                )
            )
        )
        // انتقال حرف بين حقلين متجاورين لا يلتبس بفضل أطوال الحقول.
        assertNotEquals(
            OrderLogic.ordersFingerprint(
                listOf(realOrder(OrderStatus.PENDING).copy(phone = "أ", notes = "ب"))
            ),
            OrderLogic.ordersFingerprint(
                listOf(realOrder(OrderStatus.PENDING).copy(phone = "أب", notes = ""))
            )
        )
    }

    @Test
    fun cancelledOrderHasNoTrackingStages() {
        val order = realOrder(OrderStatus.CANCELLED)
        assertTrue(OrderLogic.trackingStages(order).isEmpty())
        assertFalse(order.canCancel())
    }

    @Test
    fun cancelOnlyWhilePending() {
        assertTrue(realOrder(OrderStatus.PENDING).canCancel())
        assertFalse(realOrder(OrderStatus.ACCEPTED).canCancel())
        assertFalse(realOrder(OrderStatus.PREPARING).canCancel())
        assertFalse(realOrder(OrderStatus.ON_THE_WAY).canCancel())
        assertFalse(realOrder(OrderStatus.DELIVERED).canCancel())
    }

    @Test
    fun serverOrderStatusDoesNotAdvanceByTime() {
        // طلب الخادم حالته كما هي مهما مر الوقت؛ التجريبي المحلي وحده يتقدم.
        val order = realOrder(OrderStatus.PENDING)
        val muchLater = order.createdAt + 24 * 60 * 60_000L
        assertEquals(OrderStatus.PENDING, order.effectiveStatus(muchLater))
        val demo = order.copy(providerId = "", serverId = "")
        assertEquals(OrderStatus.DELIVERED, demo.effectiveStatus(muchLater))
    }

    @Test
    fun orderWithProviderAndCourierRoundTrips() {
        val order = realOrder(OrderStatus.ON_THE_WAY).apply {
            pickedUpAt = 1_700_000_660_000L
            onTheWayAt = 1_700_000_700_000L
            pickupPhoto = "/9j/4AAQSkZJRgABAQAAAQABAAD"
            pickupPhotoAt = 1_700_000_660_000L
            deliveryPhoto = "/9j/4AAQSkZJRgABAQAAAQABAAC"
            deliveryPhotoAt = 1_700_000_900_000L
        }
        val fields = FirestoreJson.orderToFields(order, "customer-uid-1")
        // كل حقول النموذج الموحد مكتوبة بقيمها وأنواعها.
        assertEquals("customer-uid-1", fields["ownerId"])
        assertEquals("وقاص", fields["customerName"])
        assertEquals("0912345678", fields["customerPhone"])
        assertEquals(15.58, fields["customerLat"] as Double, 0.0001)
        assertEquals("provider-uid-1", fields["providerId"])
        assertEquals("restaurant", fields["providerType"])
        assertEquals("2 × صحن فول مخصوص — 5000", fields["itemsText"])
        assertEquals(5_000L, fields["subtotal"])
        assertEquals(1_500L, fields["deliveryFee"])
        assertEquals(6_500L, fields["total"])
        assertEquals("on_the_way", fields["status"])
        assertEquals("courier-uid-1", fields["courierId"])
        assertEquals(order.pickupPhoto, fields["pickupPhoto"])
        assertEquals(order.pickupPhotoAt, fields["pickupPhotoAt"])
        assertEquals(order.deliveryPhoto, fields["deliveryPhoto"])
        assertEquals(order.deliveryPhotoAt, fields["deliveryPhotoAt"])
        assertEquals(15.60, fields["courierLat"] as Double, 0.0001)

        val decoded = FirestoreJson.decodeFields(FirestoreJson.encodeFields(fields))
        val restored = FirestoreJson.orderFromFields(decoded, "doc-1")
        assertEquals(order.id, restored.id)
        assertEquals(OrderStatus.ON_THE_WAY, restored.status)
        assertEquals("provider-uid-1", restored.providerId)
        assertEquals("أم درمان — بيت المال", restored.providerDistrict)
        assertEquals(15.62, restored.providerLat, 0.0001)
        assertEquals("محمد المندوب", restored.courierName)
        assertEquals("0922222222", restored.courierPhone)
        assertEquals(order.acceptedAt, restored.acceptedAt)
        assertEquals(order.readyAt, restored.readyAt)
        assertEquals(order.pickedUpAt, restored.pickedUpAt)
        assertEquals(order.onTheWayAt, restored.onTheWayAt)
        assertEquals(order.pickupPhoto, restored.pickupPhoto)
        assertEquals(order.pickupPhotoAt, restored.pickupPhotoAt)
        assertEquals(order.deliveryPhoto, restored.deliveryPhoto)
        assertEquals(order.deliveryPhotoAt, restored.deliveryPhotoAt)
        assertTrue(restored.hasPickupPhoto)
        assertTrue(restored.hasDeliveryPhoto)
        assertTrue(restored.isRealProviderOrder)
        assertTrue(restored.hasCourierLocation)
    }

    @Test
    fun legacyOrderFieldsStillDecode() {
        val fields = mapOf<String, Any?>(
            "ownerId" to "uid-1",
            "localId" to "ORD-old",
            "type" to "GROCERY",
            "title" to "سوبرماركت النيل الأزرق",
            "lines" to listOf(
                mapOf("name" to "طماطم", "quantity" to 2L, "unitPrice" to 3_000L)
            ),
            "subtotal" to 6_000L,
            "deliveryFee" to 2_000L,
            "total" to 8_000L,
            "address" to "الخرطوم — الرياض",
            "phone" to "0912345678",
            "createdAt" to 1_700_000_000_000L,
            "status" to "ON_WAY"
        )
        val restored = FirestoreJson.orderFromFields(fields, "doc-old")
        assertEquals(OrderStatus.ON_THE_WAY, restored.status)
        assertEquals("سوبرماركت النيل الأزرق", restored.title)
        assertEquals("الخرطوم — الرياض", restored.address)
        assertEquals(1, restored.lines.size)
        assertFalse(restored.isRealProviderOrder)
        assertEquals("", restored.pickupPhoto)
        assertEquals(0L, restored.pickupPhotoAt)
        assertEquals("", restored.deliveryPhoto)
        assertEquals(0L, restored.deliveryPhotoAt)
        assertFalse(restored.hasPickupPhoto)
        assertFalse(restored.hasDeliveryPhoto)
    }

    @Test
    fun itemsTextBuildsAndParses() {
        val lines = listOf(
            OrderLine("صحن فول مخصوص", 2, 2_500),
            OrderLine("عصير كركديه", 1, 1_000)
        )
        val text = OrderLogic.itemsText(lines)
        assertEquals("2 × صحن فول مخصوص — 5000\n1 × عصير كركديه — 1000", text)
        val parsed = OrderLogic.parseItemsText(text)
        assertEquals(2, parsed.size)
        assertEquals("صحن فول مخصوص", parsed[0].name)
        assertEquals(2, parsed[0].quantity)
        assertEquals(2_500L, parsed[0].unitPrice)
        assertEquals(1_000L, parsed[1].lineTotal)
    }

    @Test
    fun providerAndProductsDecodeAndFilterAvailable() {
        val provider = FirestoreJson.providerFromFields(
            mapOf(
                "ownerId" to "provider-uid-1",
                "name" to "بقالة البركة",
                "type" to "grocery",
                "description" to "مقاضي الحي",
                "district" to "الخرطوم — جبرة",
                "address" to "شارع الصحافة",
                "phone" to "0933333333",
                "deliveryFee" to 2_000L,
                "minOrder" to 4_000L,
                "open" to false,
                "lat" to 15.5400,
                "lng" to 32.5200,
                "createdAt" to 1_700_000_000_000L,
                "updatedAt" to 1_700_000_100_000L
            ),
            "provider-uid-1"
        )
        assertEquals(ProviderType.GROCERY, provider.type)
        assertEquals("بقالة وسوبرماركت", provider.type.label)
        assertFalse(provider.open)
        assertTrue(provider.hasLocation)

        val products = listOf(
            ProviderProduct(
                id = "p1", providerId = "provider-uid-1",
                category = "خضار", name = "طماطم", price = 3_000, available = true
            ),
            ProviderProduct(
                id = "p2", providerId = "provider-uid-1",
                category = "خضار", name = "بطاطس", price = 2_800, available = false
            ),
            ProviderProduct(
                id = "p3", providerId = "other-provider",
                category = "خضار", name = "خيار", price = 2_500, available = true
            )
        )
        val store = provider.toStore(products)
        // المتاح فقط ومن هذا المقدم فقط.
        assertEquals(listOf("طماطم"), store.products.map { it.name })
        assertEquals(2_000L, store.deliveryFee)
        assertEquals(4_000L, store.minOrder)
        assertFalse(store.isOpen)
        assertTrue(store.isRealProvider)
    }

    @Test
    fun providerDeliveryFeeIsRespectedWithoutFreeThreshold() {
        val provider = Provider(
            id = "provider-uid-1", ownerId = "provider-uid-1",
            name = "مطعم", type = ProviderType.RESTAURANT,
            deliveryFee = 1_500, minOrder = 3_000, open = true
        )
        val product = ProviderProduct(
            id = "p1", providerId = "provider-uid-1",
            category = "أطباق", name = "شية ضأن", price = 16_000, available = true
        )
        val store = provider.toStore(listOf(product))
        val cart = Cart()
        repeat(4) { cart.add(store, store.products.first()) }
        // فوق حد الإعفاء التجريبي، ورسم المقدم يبقى كما هو.
        assertEquals(64_000L, cart.subtotal)
        assertEquals(1_500L, cart.deliveryFee)
        assertEquals(65_500L, cart.total)
        assertTrue(cart.meetsMinOrder)
    }

    @Test
    fun cancelPatchWritesOnlyCancelFields() {
        val patch = FirestoreJson.orderCancelPatch(1_700_000_000_000L, "ألغاه العميل")
        assertEquals(
            setOf("status", "cancelledAt", "cancelReason", "updatedAt"),
            patch.keys
        )
        assertEquals("cancelled", patch["status"])
    }

    @Test
    fun mapProjectionNorthUpEastRightWithinPadding() {
        val khartoum = GeoPoint.KHARTOUM
        val north = GeoPoint(khartoum.lat + 0.05, khartoum.lng)
        val east = GeoPoint(khartoum.lat, khartoum.lng + 0.05)
        val points = MapProjection.project(
            listOf(khartoum, north, east),
            width = 400f, height = 300f, padding = 40f
        )
        assertEquals(3, points.size)
        // الشمال أعلى (y أصغر) والشرق يمينًا (x أكبر).
        assertTrue(points[1].y < points[0].y)
        assertTrue(points[2].x > points[0].x)
        points.forEach { point ->
            assertTrue(point.x in 40f..360f)
            assertTrue(point.y in 40f..260f)
        }
    }

    @Test
    fun mapProjectionSingleAndIdenticalPointsCenter() {
        val single = MapProjection.project(
            listOf(GeoPoint.KHARTOUM), width = 400f, height = 300f, padding = 40f
        )
        assertEquals(200f, single[0].x, 0.01f)
        assertEquals(150f, single[0].y, 0.01f)

        val identical = MapProjection.project(
            listOf(GeoPoint.KHARTOUM, GeoPoint.KHARTOUM),
            width = 400f, height = 300f, padding = 40f
        )
        assertEquals(identical[0].x, identical[1].x, 0.01f)
        assertEquals(identical[0].y, identical[1].y, 0.01f)
        assertTrue(
            MapProjection.project(emptyList(), 400f, 300f, 40f).isEmpty()
        )
    }

    @Test
    fun geoPointValidityAndKhartoumDefault() {
        assertTrue(GeoPoint.KHARTOUM.isValid)
        assertEquals(15.5007, GeoPoint.KHARTOUM.lat, 0.00001)
        assertEquals(32.5599, GeoPoint.KHARTOUM.lng, 0.00001)
        assertFalse(GeoPoint(0.0, 0.0).isValid)
        assertFalse(GeoPoint(91.0, 32.0).isValid)
        assertFalse(GeoPoint(15.0, 181.0).isValid)
    }
}
