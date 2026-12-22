package com.waqas.sudanprovider.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * حالة العضو كما يديرها صاحب التطبيق من تطبيق الأدمن القادم.
 * العميل لا يستطيع تغييرها من هذا التطبيق إطلاقًا؛ يقرأها فقط.
 */
enum class MemberStatus(val serverValue: String) {
    ACTIVE("active"),
    FROZEN("frozen"),
    /** لم تُعرف الحالة بعد (لم يكتمل الفحص أو تعذر الاتصال). */
    UNKNOWN("unknown");

    companion object {
        fun fromServer(value: String?): MemberStatus =
            values().firstOrNull { it.serverValue == value } ?: UNKNOWN
    }
}

/** مستند العضو في مجموعة users، مفتاحه معرّف حسابه. */
data class Member(
    val uid: String,
    val email: String,
    val name: String = "",
    val phone: String = "",
    val district: String = "",
    val status: MemberStatus = MemberStatus.ACTIVE,
    val role: String = ROLE_MEMBER,
    /** نوع الحساب في المنظومة الثلاثية: customer/provider/courier. */
    val accountType: String = ACCOUNT_CUSTOMER,
    val createdAt: Long = 0L,
    val lastLoginAt: Long = 0L
) {
    companion object {
        const val ROLE_MEMBER = "member"
        const val ROLE_ADMIN = "admin"
        const val ACCOUNT_CUSTOMER = "customer"
        const val ACCOUNT_PROVIDER = "provider"
        const val ACCOUNT_COURIER = "courier"
    }
}

/** منطق نقي لحالة العضو، قابل للاختبار دون شبكة أو واجهة. */
object MemberLogic {

    const val FROZEN_MESSAGE =
        "حسابك مجمّد مؤقتًا، تواصل مع إدارة خدماتنا."
    const val DELETED_MESSAGE =
        "حسابك لم يعد متاحًا، تواصل مع إدارة خدماتنا."

    /** المجمّد لا يطلب ولا يحجز؛ المجهول (فحص لم يكتمل) لا يُحبس. */
    fun canPlaceOrders(status: MemberStatus): Boolean =
        status != MemberStatus.FROZEN

    fun isFrozen(status: MemberStatus): Boolean =
        status == MemberStatus.FROZEN

    /**
     * هل يُنشأ مستند العضو عند غيابه؟ نعم عند أول دخول فقط؛
     * إن كان مسجلًا من قبل واختفى المستند فقد حذفه الأدمن،
     * فلا يُعاد إنشاؤه من تطبيق العميل.
     */
    fun shouldCreateMemberDoc(docExists: Boolean, wasRegisteredBefore: Boolean): Boolean =
        !docExists && !wasRegisteredBefore

    fun isDeletedMember(docExists: Boolean, wasRegisteredBefore: Boolean): Boolean =
        !docExists && wasRegisteredBefore
}
