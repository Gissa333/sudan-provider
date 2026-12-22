package com.waqas.sudanprovider.net

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * إعدادات الخادم الخاص، مدمجة داخليًا في التطبيق.
 * لا تظهر للعميل ولا تُعدَّل من الواجهة ولا تُحفظ في التخزين؛
 * هذا الملف هو المصدر الوحيد لها، وتغييرها يكون بنسخة جديدة
 * من صاحب التطبيق فقط. الحماية الحقيقية بقواعد أمان قاعدة
 * البيانات التي تجعل كل عضو يرى بياناته وحده.
 */
object FirebaseConfig {
    const val PROJECT_ID: String = "khadamatna-sudan"
    const val WEB_API_KEY: String = "AIzaSyAou_Ywk_wf7dXKtJVBLxTaVPehfnyZP2M"

    val isEmbedded: Boolean
        get() = PROJECT_ID.isNotBlank() && WEB_API_KEY.isNotBlank()
}
