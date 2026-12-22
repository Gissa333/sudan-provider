package com.waqas.sudanprovider

import com.waqas.sudanprovider.data.Member
import com.waqas.sudanprovider.data.MemberLogic
import com.waqas.sudanprovider.data.MemberStatus
import com.waqas.sudanprovider.net.FirestoreJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemberTest {

    @Test
    fun statusParsesServerValues() {
        assertEquals(MemberStatus.ACTIVE, MemberStatus.fromServer("active"))
        assertEquals(MemberStatus.FROZEN, MemberStatus.fromServer("frozen"))
        assertEquals(MemberStatus.UNKNOWN, MemberStatus.fromServer(null))
        assertEquals(MemberStatus.UNKNOWN, MemberStatus.fromServer("شيء آخر"))
    }

    @Test
    fun frozenMemberCannotPlaceOrders() {
        assertFalse(MemberLogic.canPlaceOrders(MemberStatus.FROZEN))
        assertTrue(MemberLogic.isFrozen(MemberStatus.FROZEN))
        assertTrue(MemberLogic.canPlaceOrders(MemberStatus.ACTIVE))
        // فحص لم يكتمل لا يحبس العميل.
        assertTrue(MemberLogic.canPlaceOrders(MemberStatus.UNKNOWN))
    }

    @Test
    fun memberDocCreatedOnlyOnFirstLogin() {
        assertTrue(
            MemberLogic.shouldCreateMemberDoc(
                docExists = false, wasRegisteredBefore = false
            )
        )
        // حذفه الأدمن: لا يُعاد إنشاؤه من تطبيق العميل.
        assertFalse(
            MemberLogic.shouldCreateMemberDoc(
                docExists = false, wasRegisteredBefore = true
            )
        )
        assertTrue(
            MemberLogic.isDeletedMember(
                docExists = false, wasRegisteredBefore = true
            )
        )
        assertFalse(
            MemberLogic.isDeletedMember(
                docExists = true, wasRegisteredBefore = true
            )
        )
    }

    @Test
    fun memberFieldsRoundTripWithFixedStatusAndRole() {
        val member = Member(
            uid = "uid-5",
            email = "member@example.com",
            name = "وقاص",
            phone = "0912345678",
            district = "الخرطوم — الرياض",
            // حتى لو حمل النموذج حالة أخرى، الإنشاء ثابت active/member.
            status = MemberStatus.FROZEN,
            role = Member.ROLE_ADMIN,
            createdAt = 1_700_000_000_000L,
            lastLoginAt = 1_700_000_100_000L
        )
        val fields = FirestoreJson.memberToFields(member)
        assertEquals("active", fields["status"])
        assertEquals("member", fields["role"])
        assertEquals("provider", fields["accountType"])
        val decoded = FirestoreJson.decodeFields(FirestoreJson.encodeFields(fields))
        val restored = FirestoreJson.memberFromFields(decoded, "uid-5")
        assertEquals("uid-5", restored.uid)
        assertEquals(member.email, restored.email)
        assertEquals(member.name, restored.name)
        assertEquals(member.district, restored.district)
        assertEquals(MemberStatus.ACTIVE, restored.status)
        assertEquals(Member.ROLE_MEMBER, restored.role)
        assertEquals(member.createdAt, restored.createdAt)
    }

    @Test
    fun frozenStatusSurvivesDecoding() {
        val fields = mapOf<String, Any?>(
            "email" to "member@example.com",
            "status" to "frozen",
            "role" to "member"
        )
        val restored = FirestoreJson.memberFromFields(fields, "uid-6")
        assertEquals(MemberStatus.FROZEN, restored.status)
        assertFalse(MemberLogic.canPlaceOrders(restored.status))
    }

    @Test
    fun profilePatchNeverTouchesStatusRoleOrEmail() {
        val patch = FirestoreJson.memberProfilePatch(
            name = "وقاص",
            phone = "",
            district = "أم درمان — الثورة",
            lastLoginAt = 1_700_000_200_000L
        )
        assertFalse(patch.containsKey("status"))
        assertFalse(patch.containsKey("role"))
        assertFalse(patch.containsKey("email"))
        // المزامنة من تطبيق العميل تثبّت نوع الحساب customer.
        assertEquals("provider", patch["accountType"])
        // الفارغ لا يمسح بيانات محفوظة.
        assertFalse(patch.containsKey("phone"))
        assertEquals("وقاص", patch["name"])
        assertEquals(1_700_000_200_000L, patch["lastLoginAt"])
    }
}
