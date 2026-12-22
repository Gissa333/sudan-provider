package com.waqas.sudanprovider

import com.waqas.sudanprovider.data.OrderStatus
import com.waqas.sudanprovider.data.Provider
import com.waqas.sudanprovider.data.ProviderLogic
import com.waqas.sudanprovider.data.ProviderProduct
import com.waqas.sudanprovider.data.ProviderType
import com.waqas.sudanprovider.net.FirestoreJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** اختبارات تطبيق مقدم الخدمة على النموذج الموحد حرفيًا. */
class ProviderTest {

    @Test
    fun providerFieldsRoundTripWithUnifiedModel() {
        val provider = Provider(
            id = "uid-9",
            ownerId = "uid-9",
            name = "مطعم النيل",
            type = ProviderType.RESTAURANT,
            description = "أسماك نيلية",
            district = "الخرطوم — الرياض",
            address = "شارع النيل",
            phone = "0912345678",
            deliveryFee = 3_000L,
            minOrder = 10_000L,
            open = true,
            lat = 15.5007,
            lng = 32.5599,
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_100_000L
        )
        val fields = FirestoreJson.providerToFields(provider)
        assertEquals("uid-9", fields["ownerId"])
        assertEquals("restaurant", fields["type"])
        assertEquals(3_000L, fields["deliveryFee"])
        val decoded = FirestoreJson.decodeFields(FirestoreJson.encodeFields(fields))
        val restored = FirestoreJson.providerFromFields(decoded, "uid-9")
        assertEquals(provider.name, restored.name)
        assertEquals(provider.type, restored.type)
        assertEquals(provider.deliveryFee, restored.deliveryFee)
        assertEquals(provider.minOrder, restored.minOrder)
        assertEquals(provider.open, restored.open)
        assertEquals(provider.lat, restored.lat, 0.0001)
        assertEquals(provider.lng, restored.lng, 0.0001)
        assertTrue(restored.hasLocation)
    }

    @Test
    fun productFieldsRoundTripWithProviderId() {
        val product = ProviderProduct(
            id = "p1",
            providerId = "uid-9",
            providerName = "مطعم النيل",
            providerType = "restaurant",
            category = "أطباق رئيسية",
            name = "سمك مقلي",
            description = "مع الرز والسلطة",
            price = 15_000L,
            available = false,
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_100_000L
        )
        val fields = FirestoreJson.productToFields(product)
        assertEquals("uid-9", fields["providerId"])
        assertEquals(15_000L, fields["price"])
        val decoded = FirestoreJson.decodeFields(FirestoreJson.encodeFields(fields))
        val restored = FirestoreJson.productFromFields(decoded, "p1")
        assertEquals(product.name, restored.name)
        assertEquals(product.category, restored.category)
        assertEquals(product.price, restored.price)
        assertFalse(restored.available)
    }

    @Test
    fun providerTransitionsFollowUnifiedStages() {
        assertEquals(OrderStatus.ACCEPTED, ProviderLogic.nextStatus(OrderStatus.PENDING))
        assertEquals(OrderStatus.PREPARING, ProviderLogic.nextStatus(OrderStatus.ACCEPTED))
        assertEquals(OrderStatus.READY, ProviderLogic.nextStatus(OrderStatus.PREPARING))
        assertNull(ProviderLogic.nextStatus(OrderStatus.READY))
        assertNull(ProviderLogic.nextStatus(OrderStatus.ON_THE_WAY))
        assertNull(ProviderLogic.nextStatus(OrderStatus.DELIVERED))
        assertNull(ProviderLogic.nextStatus(OrderStatus.CANCELLED))
    }

    @Test
    fun cancelOnlyBeforeReady() {
        assertTrue(ProviderLogic.canCancel(OrderStatus.PENDING))
        assertTrue(ProviderLogic.canCancel(OrderStatus.ACCEPTED))
        assertTrue(ProviderLogic.canCancel(OrderStatus.PREPARING))
        assertFalse(ProviderLogic.canCancel(OrderStatus.READY))
        assertFalse(ProviderLogic.canCancel(OrderStatus.PICKED_UP))
        assertFalse(ProviderLogic.canCancel(OrderStatus.DELIVERED))
    }

    @Test
    fun orderPatchWritesOnlyStatusAndStageFields() {
        val now = 1_700_000_300_000L
        val accepted = FirestoreJson.providerOrderPatch(OrderStatus.ACCEPTED, now)
        assertEquals(
            setOf("status", "updatedAt", "acceptedAt", "protocolStage"),
            accepted.keys
        )
        assertEquals("accepted", accepted["status"])
        assertEquals("requested", accepted["protocolStage"])
        assertEquals(now, accepted["acceptedAt"])

        val ready = FirestoreJson.providerOrderPatch(OrderStatus.READY, now)
        assertEquals(
            setOf("status", "updatedAt", "readyAt", "protocolStage"),
            ready.keys
        )
        assertEquals("ready", ready["status"])
        assertEquals("ready", ready["protocolStage"])

        val cancelled = FirestoreJson.providerOrderPatch(
            OrderStatus.CANCELLED, now, "ألغاه مقدم الخدمة"
        )
        assertEquals(
            setOf(
                "status", "updatedAt", "cancelledAt", "cancelReason",
                "protocolStage"
            ),
            cancelled.keys
        )
        assertEquals("cancelled", cancelled["status"])
        assertEquals("cancelled", cancelled["protocolStage"])
        assertEquals("ألغاه مقدم الخدمة", cancelled["cancelReason"])
    }
}
