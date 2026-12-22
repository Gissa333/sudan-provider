package com.waqas.sudanprovider

import com.waqas.sudanprovider.data.AgreementType
import com.waqas.sudanprovider.data.Order
import com.waqas.sudanprovider.data.OrderEventKind
import com.waqas.sudanprovider.data.OrderEventLogic
import com.waqas.sudanprovider.data.OrderLogic
import com.waqas.sudanprovider.data.OrderSection
import com.waqas.sudanprovider.data.OrderStatus
import com.waqas.sudanprovider.data.ProtocolLogic
import com.waqas.sudanprovider.data.ProtocolStage
import com.waqas.sudanprovider.data.ProviderProtocolAction
import com.waqas.sudanprovider.data.ServiceType
import com.waqas.sudanprovider.net.FirestoreJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * اختبارات بروتوكولات الخدمات عند مقدم الخدمة: أقسام منفصلة،
 * ولكل خدمة مراحلها وأزرارها ورقعها فقط، وإشعار انتقال
 * البروتوكول بالنغمة الإلزامية نفسها دون تكرار.
 */
class ProtocolTest {

    private fun order(
        serviceType: String = "restaurant",
        providerType: String = serviceType,
        status: OrderStatus = OrderStatus.PENDING,
        protocolStage: String = "requested",
        confirmedPrice: Long = 0L,
        substituteNote: String = ""
    ): Order = Order(
        id = "ORD-1",
        type = ServiceType.OTHER,
        title = "خدمة",
        lines = emptyList(),
        subtotal = 10_000L,
        deliveryFee = 1_000L,
        total = 11_000L,
        address = "الخرطوم — الرياض",
        phone = "0912345678",
        notes = "",
        createdAt = 1_700_000_000_000L,
        status = status,
        serverId = "doc-1",
        customerName = "أحمد",
        providerId = "provider-1",
        providerType = providerType,
        serviceType = serviceType,
        protocolStage = protocolStage,
        confirmedPrice = confirmedPrice,
        substituteNote = substituteNote
    )

    private fun actionsOf(order: Order): List<ProviderProtocolAction> =
        ProtocolLogic.actions(order).map { it.action }

    @Test
    fun allProtocolStagesParseAndWriteServerValues() {
        val expected = listOf(
            "requested", "agreement_offered", "agreement_active",
            "trip_ready", "trip_picked_up", "trip_delivered",
            "returning", "completed", "cancelled",
            "availability_check", "price_confirmed",
            "substitution_offered", "substitution_approved",
            "preparing", "ready", "picked_up", "on_the_way",
            "delivered"
        )
        assertEquals(expected, ProtocolStage.values().map { it.serverValue })
        expected.forEach { value ->
            assertEquals(value, ProtocolStage.fromServer(value)?.serverValue)
        }
        assertNull(ProtocolStage.fromServer(""))
        assertNull(ProtocolStage.fromServer("مرحلة أخرى"))
        assertEquals(
            listOf("daily", "weekly", "monthly"),
            AgreementType.values().map { it.serverValue }
        )
    }

    @Test
    fun sectionsClassifyByServiceTypeThenProviderType() {
        assertEquals(
            OrderSection.RESTAURANT,
            ProtocolLogic.sectionOf(order("restaurant"))
        )
        assertEquals(
            OrderSection.GROCERY,
            ProtocolLogic.sectionOf(order("grocery"))
        )
        assertEquals(
            OrderSection.PHARMACY,
            ProtocolLogic.sectionOf(order("pharmacy"))
        )
        assertEquals(
            OrderSection.SCHOOL_TRANSPORT,
            ProtocolLogic.sectionOf(order("school_transport"))
        )
        // طلب قديم بلا serviceType يقع في قسم providerType.
        assertEquals(
            OrderSection.SCHOOL_TRANSPORT,
            ProtocolLogic.sectionOf(
                order(serviceType = "", providerType = "school_transport")
            )
        )
        assertEquals(
            listOf(
                OrderSection.RESTAURANT, OrderSection.GROCERY,
                OrderSection.PHARMACY, OrderSection.SCHOOL_TRANSPORT
            ),
            OrderSection.mainSections
        )
        val orders = listOf(
            order("restaurant"), order("grocery"), order("grocery"),
            order("pharmacy"), order("school_transport")
        )
        assertEquals(
            2,
            ProtocolLogic.ordersInSection(orders, OrderSection.GROCERY).size
        )
        assertEquals(
            1,
            ProtocolLogic.ordersInSection(
                orders, OrderSection.SCHOOL_TRANSPORT
            ).size
        )
    }

    @Test
    fun schoolTransportActionsFollowAgreementProtocol() {
        val requested = order("school_transport")
        assertEquals(
            listOf(
                ProviderProtocolAction.OFFER_AGREEMENT,
                ProviderProtocolAction.CANCEL
            ),
            actionsOf(requested)
        )
        assertEquals("رفض الطلب", ProtocolLogic.actions(requested)[1].label)
        assertTrue(ProtocolLogic.needsAction(requested))

        // بانتظار تأكيد العميل: لا أزرار، ولا إلغاء بعد العرض.
        val offered = order(
            "school_transport",
            status = OrderStatus.ACCEPTED,
            protocolStage = "agreement_offered"
        )
        assertTrue(actionsOf(offered).isEmpty())
        assertTrue(ProtocolLogic.isWaitingCustomer(offered))
        assertFalse(ProtocolLogic.canCancel(offered))
        assertTrue(
            ProtocolLogic.stageLabel(offered).contains("تأكيد العميل للاتفاق")
        )

        val active = order(
            "school_transport",
            status = OrderStatus.ACCEPTED,
            protocolStage = "agreement_active"
        )
        assertEquals(
            listOf(ProviderProtocolAction.TRIP_READY),
            actionsOf(active)
        )
        assertEquals(
            "رحلة اليوم جاهزة",
            ProtocolLogic.primaryAction(active)?.label
        )

        val tripReady = order(
            "school_transport",
            status = OrderStatus.READY,
            protocolStage = "trip_ready"
        )
        assertTrue(actionsOf(tripReady).isEmpty())
        assertFalse(ProtocolLogic.canCancel(tripReady))
    }

    @Test
    fun pharmacyActionsFollowAvailabilityAndPriceProtocol() {
        val check = order("pharmacy", protocolStage = "availability_check")
        assertEquals(
            listOf(
                ProviderProtocolAction.CONFIRM_PHARMACY,
                ProviderProtocolAction.CANCEL
            ),
            actionsOf(check)
        )
        assertTrue(ProtocolLogic.needsAction(check))

        // أكّد السعر بلا بديل: المرحلة availability_check لكن
        // الانتظار عند العميل لتأكيد السعر النهائي.
        val awaitingPrice = order(
            "pharmacy",
            protocolStage = "availability_check",
            confirmedPrice = 25_000L
        )
        assertTrue(ProtocolLogic.isWaitingCustomer(awaitingPrice))
        assertFalse(ProtocolLogic.needsAction(awaitingPrice))
        assertTrue(
            ProtocolLogic.stageLabel(awaitingPrice)
                .contains("تأكيد العميل للسعر النهائي")
        )

        val offered = order(
            "pharmacy",
            protocolStage = "substitution_offered",
            confirmedPrice = 25_000L,
            substituteNote = "بديل بنفس المادة الفعالة"
        )
        assertTrue(ProtocolLogic.isWaitingCustomer(offered))
        assertTrue(
            ProtocolLogic.stageLabel(offered).contains("موافقة العميل على البديل")
        )

        // بعد تأكيد العميل للسعر أو موافقته على البديل: تحضير.
        listOf("price_confirmed", "substitution_approved").forEach { stage ->
            val confirmed = order("pharmacy", protocolStage = stage)
            assertEquals(
                listOf(
                    ProviderProtocolAction.PREPARE,
                    ProviderProtocolAction.CANCEL
                ),
                actionsOf(confirmed)
            )
        }
        val preparing = order(
            "pharmacy",
            status = OrderStatus.PREPARING,
            protocolStage = "preparing"
        )
        assertEquals(
            listOf(
                ProviderProtocolAction.READY,
                ProviderProtocolAction.CANCEL
            ),
            actionsOf(preparing)
        )
    }

    @Test
    fun groceryActionsFollowAvailabilityAndSubstitutionProtocol() {
        val check = order("grocery", protocolStage = "availability_check")
        assertEquals(
            listOf(
                ProviderProtocolAction.CONFIRM_GROCERY_AVAILABLE,
                ProviderProtocolAction.OFFER_GROCERY_SUBSTITUTE,
                ProviderProtocolAction.CANCEL
            ),
            actionsOf(check)
        )

        val offered = order(
            "grocery",
            protocolStage = "substitution_offered",
            substituteNote = "الحليب غير متوفر والبديل كذا"
        )
        assertTrue(ProtocolLogic.isWaitingCustomer(offered))
        assertFalse(ProtocolLogic.needsAction(offered))
        assertTrue(
            ProtocolLogic.stageLabel(offered)
                .contains("موافقة العميل على الاستبدال")
        )

        val approved = order("grocery", protocolStage = "substitution_approved")
        assertEquals(
            ProviderProtocolAction.PREPARE,
            ProtocolLogic.primaryAction(approved)?.action
        )
        val preparing = order(
            "grocery",
            status = OrderStatus.PREPARING,
            protocolStage = "preparing"
        )
        assertEquals(
            ProviderProtocolAction.READY,
            ProtocolLogic.primaryAction(preparing)?.action
        )
    }

    @Test
    fun restaurantActionsStayAsBefore() {
        assertEquals(
            listOf(
                ProviderProtocolAction.ACCEPT,
                ProviderProtocolAction.CANCEL
            ),
            actionsOf(order("restaurant"))
        )
        assertEquals(
            ProviderProtocolAction.PREPARE,
            ProtocolLogic.primaryAction(
                order("restaurant", status = OrderStatus.ACCEPTED)
            )?.action
        )
        assertEquals(
            ProviderProtocolAction.READY,
            ProtocolLogic.primaryAction(
                order(
                    "restaurant",
                    status = OrderStatus.PREPARING,
                    protocolStage = "preparing"
                )
            )?.action
        )
        assertTrue(
            actionsOf(
                order(
                    "restaurant",
                    status = OrderStatus.READY,
                    protocolStage = "ready"
                )
            ).isEmpty()
        )
    }

    @Test
    fun legacyOrdersDeriveStageFromStatusAndService() {
        assertEquals(
            ProtocolStage.AVAILABILITY_CHECK,
            ProtocolLogic.effectiveStage(
                order("pharmacy", protocolStage = "")
            )
        )
        assertEquals(
            ProtocolStage.AVAILABILITY_CHECK,
            ProtocolLogic.effectiveStage(order("grocery", protocolStage = ""))
        )
        assertEquals(
            ProtocolStage.REQUESTED,
            ProtocolLogic.effectiveStage(
                order("school_transport", protocolStage = "")
            )
        )
        assertEquals(
            ProtocolStage.TRIP_READY,
            ProtocolLogic.effectiveStage(
                order(
                    "school_transport",
                    status = OrderStatus.READY,
                    protocolStage = ""
                )
            )
        )
    }

    @Test
    fun stageSequencesArePerSection() {
        val school = ProtocolLogic.stageSequence(
            order(
                "school_transport",
                status = OrderStatus.ACCEPTED,
                protocolStage = "agreement_active"
            )
        )
        assertEquals(
            listOf(
                "requested", "agreement_offered", "agreement_active",
                "trip_ready", "trip_picked_up", "trip_delivered",
                "returning", "completed"
            ),
            school.map { it.stage.serverValue }
        )
        assertEquals(
            "agreement_active",
            school.single { it.current }.stage.serverValue
        )
        assertTrue(school.take(3).all { it.reached })
        assertFalse(school.drop(3).any { it.reached })

        val pharmacy = ProtocolLogic.stageSequence(
            order("pharmacy", protocolStage = "availability_check")
        )
        assertEquals("availability_check", pharmacy.first().stage.serverValue)
        assertTrue(pharmacy.any { it.stage == ProtocolStage.PRICE_CONFIRMED })

        val grocery = ProtocolLogic.stageSequence(
            order("grocery", protocolStage = "substitution_offered")
        )
        assertEquals(
            "substitution_offered",
            grocery.single { it.current }.stage.serverValue
        )

        assertTrue(
            ProtocolLogic.stageSequence(
                order(
                    "restaurant",
                    status = OrderStatus.CANCELLED,
                    protocolStage = "cancelled"
                )
            ).isEmpty()
        )
    }

    @Test
    fun agreementPatchWritesOnlyAgreementFields() {
        val now = 1_700_000_300_000L
        val patch = FirestoreJson.providerAgreementPatch(
            now = now,
            agreementType = AgreementType.MONTHLY,
            agreementPrice = 150_000L,
            agreementStart = 1_700_000_000_000L,
            agreementEnd = 1_702_592_000_000L,
            pickupTime = "06:30",
            returnTime = "14:00",
            driverName = "خالد السائق"
        )
        assertEquals(
            setOf(
                "status", "protocolStage", "agreementType",
                "agreementPrice", "agreementStart", "agreementEnd",
                "pickupTime", "returnTime", "driverName",
                "acceptedAt", "updatedAt"
            ),
            patch.keys
        )
        assertEquals("accepted", patch["status"])
        assertEquals("agreement_offered", patch["protocolStage"])
        assertEquals("monthly", patch["agreementType"])
        assertEquals(150_000L, patch["agreementPrice"])
        // حقول العميل لا تُكتب من المقدم أبدًا.
        assertFalse(patch.containsKey("studentName"))
        assertFalse(patch.containsKey("schoolName"))
        assertFalse(patch.containsKey("serviceType"))

        val trip = FirestoreJson.providerTripReadyPatch(now)
        assertEquals(
            setOf("status", "protocolStage", "readyAt", "updatedAt"),
            trip.keys
        )
        assertEquals("ready", trip["status"])
        assertEquals("trip_ready", trip["protocolStage"])
    }

    @Test
    fun pharmacyAndGroceryPatchesWriteOnlyTheirFields() {
        val now = 1_700_000_300_000L
        // بلا بديل: بانتظار تأكيد العميل للسعر بمرحلة واضحة.
        val noSubstitute = FirestoreJson.providerPharmacyConfirmPatch(
            now, 25_000L, "الدواء متوفر", ""
        )
        assertEquals("availability_check", noSubstitute["protocolStage"])
        assertEquals(25_000L, noSubstitute["confirmedPrice"])
        assertFalse(noSubstitute.containsKey("status"))
        assertFalse(noSubstitute.containsKey("prescriptionPhoto"))

        val withSubstitute = FirestoreJson.providerPharmacyConfirmPatch(
            now, 24_000L, "المطلوب غير متوفر", "بديل بنفس المادة"
        )
        assertEquals(
            "substitution_offered", withSubstitute["protocolStage"]
        )

        val available = FirestoreJson.providerGroceryAvailablePatch(now)
        assertEquals("preparing", available["status"])
        assertEquals("preparing", available["protocolStage"])
        assertEquals(now, available["preparingAt"])

        val substitute = FirestoreJson.providerGrocerySubstitutePatch(
            now, "الحليب غير متوفر والبديل كذا", confirmedPrice = 12_000L
        )
        assertEquals("substitution_offered", substitute["protocolStage"])
        assertEquals(12_000L, substitute["confirmedPrice"])
        assertFalse(substitute.containsKey("status"))

        val prepare = FirestoreJson.providerPreparePatch(now)
        assertEquals(
            setOf("status", "protocolStage", "preparingAt", "updatedAt"),
            prepare.keys
        )
    }

    @Test
    fun protocolFieldsRoundTripThroughFirestoreFields() {
        val original = order(
            "school_transport",
            status = OrderStatus.ACCEPTED,
            protocolStage = "agreement_offered"
        ).apply {
            agreementType = "weekly"
            agreementPrice = 40_000L
            agreementStart = 1_700_000_000_000L
            agreementEnd = 1_700_604_800_000L
            pickupTime = "06:30"
            returnTime = "14:00"
            studentName = "محمد أحمد"
            schoolName = "مدرسة النيل الأساسية"
            driverName = "خالد السائق"
        }
        val fields = FirestoreJson.orderToFields(original, "customer-1")
        assertEquals("school_transport", fields["serviceType"])
        assertEquals("agreement_offered", fields["protocolStage"])
        assertEquals("weekly", fields["agreementType"])
        assertEquals(40_000L, fields["agreementPrice"])
        assertEquals("06:30", fields["pickupTime"])
        assertEquals("محمد أحمد", fields["studentName"])

        val restored = FirestoreJson.orderFromFields(
            FirestoreJson.decodeFields(FirestoreJson.encodeFields(fields)),
            "doc-1"
        )
        assertEquals("school_transport", restored.serviceType)
        assertEquals("agreement_offered", restored.protocolStage)
        assertEquals("weekly", restored.agreementType)
        assertEquals(40_000L, restored.agreementPrice)
        assertEquals(original.agreementStart, restored.agreementStart)
        assertEquals(original.agreementEnd, restored.agreementEnd)
        assertEquals("14:00", restored.returnTime)
        assertEquals("مدرسة النيل الأساسية", restored.schoolName)
        assertEquals("خالد السائق", restored.driverName)
        assertEquals(
            OrderSection.SCHOOL_TRANSPORT,
            ProtocolLogic.sectionOf(restored)
        )

        val pharmacy = order(
            "pharmacy", protocolStage = "substitution_offered"
        ).apply {
            prescriptionPhoto = "/9j/4AAQSkZJRgABAQAAAQABAAD"
            confirmedPrice = 25_000L
            substituteNote = "بديل بنفس المادة"
            availabilityNote = "المطلوب غير متوفر"
        }
        val pharmacyRestored = FirestoreJson.orderFromFields(
            FirestoreJson.decodeFields(
                FirestoreJson.encodeFields(
                    FirestoreJson.orderToFields(pharmacy, "customer-1")
                )
            ),
            "doc-2"
        )
        assertEquals(pharmacy.prescriptionPhoto, pharmacyRestored.prescriptionPhoto)
        assertTrue(pharmacyRestored.hasPrescriptionPhoto)
        assertEquals(25_000L, pharmacyRestored.confirmedPrice)
        assertEquals("بديل بنفس المادة", pharmacyRestored.substituteNote)
        assertEquals("المطلوب غير متوفر", pharmacyRestored.availabilityNote)
    }

    @Test
    fun fingerprintChangesWithProtocolFields() {
        val base = listOf(
            order("pharmacy", protocolStage = "availability_check")
        )
        val fingerprint = OrderLogic.ordersFingerprint(base)
        assertNotEquals(
            fingerprint,
            OrderLogic.ordersFingerprint(
                listOf(order("pharmacy", protocolStage = "price_confirmed"))
            )
        )
        assertNotEquals(
            fingerprint,
            OrderLogic.ordersFingerprint(
                listOf(
                    order(
                        "pharmacy",
                        protocolStage = "availability_check",
                        confirmedPrice = 25_000L
                    )
                )
            )
        )
    }

    @Test
    fun protocolTransitionWithoutStatusChangeIsLoudEvent() {
        // تأكيد العميل للاتفاق: الحالة accepted كما هي، والمرحلة
        // تنتقل إلى agreement_active فيصل إشعار إلزامي.
        val previous = listOf(
            order(
                "school_transport",
                status = OrderStatus.ACCEPTED,
                protocolStage = "agreement_offered"
            )
        )
        val current = listOf(
            order(
                "school_transport",
                status = OrderStatus.ACCEPTED,
                protocolStage = "agreement_active"
            )
        )
        val events = OrderEventLogic.detect(
            previous, current, isFirstLoad = false
        )
        assertEquals(1, events.size)
        assertEquals(OrderEventKind.PROTOCOL_CHANGED, events[0].kind)
        assertEquals("agreement_offered", events[0].fromProtocolStage)
        assertEquals("agreement_active", events[0].toProtocolStage)
        assertTrue(events[0].body.contains("الاتفاق مفعّل"))

        // تأكيد العميل لسعر الصيدلية حدث بروتوكول أيضًا.
        val priceEvents = OrderEventLogic.detect(
            listOf(
                order(
                    "pharmacy",
                    protocolStage = "availability_check",
                    confirmedPrice = 25_000L
                )
            ),
            listOf(
                order(
                    "pharmacy",
                    protocolStage = "price_confirmed",
                    confirmedPrice = 25_000L
                )
            ),
            isFirstLoad = false
        )
        assertEquals(1, priceEvents.size)
        assertEquals(OrderEventKind.PROTOCOL_CHANGED, priceEvents[0].kind)

        // انتقال الحالة والمرحلة معًا حدث واحد لا إشعاران.
        val bothEvents = OrderEventLogic.detect(
            listOf(order("restaurant")),
            listOf(
                order(
                    "restaurant",
                    status = OrderStatus.PREPARING,
                    protocolStage = "preparing"
                )
            ),
            isFirstLoad = false
        )
        assertEquals(1, bothEvents.size)
        assertEquals(OrderEventKind.STATUS_CHANGED, bothEvents[0].kind)

        // بصمة الحدث نفسه تمنع تكراره في النبضة التالية.
        val again = OrderEventLogic.detect(
            previous, current, isFirstLoad = false,
            seenFingerprints = events.map { it.fingerprint }.toSet()
        )
        assertTrue(again.isEmpty())
    }

    @Test
    fun agreementValidationAndTimeAndDateParsing() {
        assertEquals("06:30", ProtocolLogic.normalizeTime("6:30"))
        assertEquals("14:00", ProtocolLogic.normalizeTime("14:00"))
        assertNull(ProtocolLogic.normalizeTime("24:00"))
        assertNull(ProtocolLogic.normalizeTime("06:60"))
        assertNull(ProtocolLogic.normalizeTime("صباحًا"))

        val start = ProtocolLogic.parseDateToMillis("2026/12/23")
        assertTrue(start != null && start > 0L)
        assertEquals(
            "2026/12/23",
            ProtocolLogic.formatDateInput(start ?: 0L)
        )
        assertEquals(start, ProtocolLogic.parseDateToMillis("2026-12-23"))
        assertNull(ProtocolLogic.parseDateToMillis("2026/13/01"))
        assertNull(ProtocolLogic.parseDateToMillis("23/12/2026"))

        val end = ProtocolLogic.parseDateToMillis("2027/01/22")
        assertNull(
            ProtocolLogic.validateAgreement(
                AgreementType.MONTHLY, 150_000L, start, end,
                "06:30", "14:00", "خالد"
            )
        )
        assertTrue(
            ProtocolLogic.validateAgreement(
                AgreementType.MONTHLY, 0L, start, end,
                "06:30", "14:00", "خالد"
            ) != null
        )
        assertTrue(
            ProtocolLogic.validateAgreement(
                AgreementType.MONTHLY, 150_000L, end, start,
                "06:30", "14:00", "خالد"
            ) != null
        )
        assertTrue(
            ProtocolLogic.validateAgreement(
                AgreementType.DAILY, 5_000L, start, end,
                "25:00", "14:00", "خالد"
            ) != null
        )
        assertTrue(
            ProtocolLogic.validateAgreement(
                AgreementType.WEEKLY, 40_000L, start, end,
                "06:30", "14:00", "  "
            ) != null
        )
    }
}
