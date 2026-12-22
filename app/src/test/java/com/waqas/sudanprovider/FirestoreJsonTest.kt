package com.waqas.sudanprovider

import com.waqas.sudanprovider.data.Order
import com.waqas.sudanprovider.data.OrderLine
import com.waqas.sudanprovider.data.OrderStatus
import com.waqas.sudanprovider.data.SchoolBooking
import com.waqas.sudanprovider.data.SchoolPlan
import com.waqas.sudanprovider.data.ServiceType
import com.waqas.sudanprovider.data.TripDirection
import com.waqas.sudanprovider.net.FirestoreJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreJsonTest {

    @Test
    fun encodeValueWrapsTypes() {
        assertEquals("طماطم", FirestoreJson.encodeValue("طماطم").getString("stringValue"))
        assertEquals("5000", FirestoreJson.encodeValue(5_000L).getString("integerValue"))
        assertEquals(true, FirestoreJson.encodeValue(true).getBoolean("booleanValue"))
        assertEquals(4.5, FirestoreJson.encodeValue(4.5).getDouble("doubleValue"), 0.001)
    }

    @Test
    fun fieldsRoundTrip() {
        val fields = mapOf<String, Any?>(
            "name" to "وقاص",
            "total" to 12_500L,
            "paid" to false,
            "lines" to listOf(mapOf("name" to "فول", "quantity" to 2, "unitPrice" to 2_500L))
        )
        val decoded = FirestoreJson.decodeFields(FirestoreJson.encodeFields(fields))
        assertEquals("وقاص", decoded["name"])
        assertEquals(12_500L, decoded["total"])
        assertEquals(false, decoded["paid"])
        val lines = decoded["lines"] as List<*>
        val first = lines.first() as Map<*, *>
        assertEquals("فول", first["name"])
        assertEquals(2L, first["quantity"])
    }

    @Test
    fun orderFieldsRoundTrip() {
        val order = Order(
            id = "ORD-1234",
            type = ServiceType.RESTAURANT,
            title = "مطعم فول النيل",
            lines = listOf(OrderLine("صحن فول مخصوص", 2, 2_500)),
            subtotal = 5_000,
            deliveryFee = 1_500,
            total = 6_500,
            address = "أم درمان — بيت المال",
            phone = "0912345678",
            notes = "بدون بصل",
            createdAt = 1_700_000_000_000L,
            status = OrderStatus.PREPARING
        )
        val fields = FirestoreJson.orderToFields(order, "uid-1")
        assertEquals("uid-1", fields["ownerId"])
        // الحالة تُكتب بقيمتها الموحدة على الخادم.
        assertEquals("preparing", fields["status"])
        assertEquals("2 × صحن فول مخصوص — 5000", fields["itemsText"])
        val decodedFields = FirestoreJson.decodeFields(FirestoreJson.encodeFields(fields))
        val restored = FirestoreJson.orderFromFields(decodedFields, "server-doc-9")
        assertEquals(order.id, restored.id)
        assertEquals(order.type, restored.type)
        assertEquals(order.title, restored.title)
        assertEquals(order.total, restored.total)
        assertEquals(order.status, restored.status)
        assertEquals("server-doc-9", restored.serverId)
        assertEquals(1, restored.lines.size)
        assertEquals(2, restored.lines.first().quantity)
    }

    @Test
    fun bookingFieldsRoundTrip() {
        val booking = SchoolBooking(
            id = "BUS-77",
            studentName = "محمد وقاص",
            school = "مدرسة النيل الأساسية — الخرطوم",
            area = "الخرطوم — جبرة",
            pickupPoint = "جنب الجامع",
            plan = SchoolPlan.MONTHLY,
            direction = TripDirection.BOTH,
            daysPerWeek = 5,
            price = 97_500,
            phone = "0912345678",
            notes = "",
            createdAt = 1_700_000_000_000L
        )
        val fields = FirestoreJson.bookingToFields(booking, "uid-2")
        val decodedFields = FirestoreJson.decodeFields(FirestoreJson.encodeFields(fields))
        val restored = FirestoreJson.bookingFromFields(decodedFields, "doc-3")
        assertEquals(booking.studentName, restored.studentName)
        assertEquals(booking.plan, restored.plan)
        assertEquals(booking.direction, restored.direction)
        assertEquals(booking.price, restored.price)
        assertEquals("doc-3", restored.serverId)
    }

    @Test
    fun ownerQueryTargetsCollectionAndOwner() {
        val body = FirestoreJson.ownerQueryBody("orders", "uid-9")
        val structured = body.getJSONObject("structuredQuery")
        val from = structured.getJSONArray("from").getJSONObject(0)
        assertEquals("orders", from.getString("collectionId"))
        val filter = structured.getJSONObject("where").getJSONObject("fieldFilter")
        assertEquals("ownerId", filter.getJSONObject("field").getString("fieldPath"))
        assertEquals("EQUAL", filter.getString("op"))
        assertEquals("uid-9", filter.getJSONObject("value").getString("stringValue"))
        assertTrue(structured.getInt("limit") > 0)
    }
}
