plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.waqas.sudanprovider"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.waqas.sudanprovider"
        minSdk = 24
        targetSdk = 34
        versionCode = 4
        versionName = "1.0.3"
        testInstrumentationRunner = "android.test.InstrumentationTestRunner"
    }

    // نغمة الإشعار WAV تبقى غير مضغوطة حتى تُقرأ كملف مباشرة
    // لقناة الإشعارات ومشغّل النغمة داخل التطبيق.
    androidResources {
        noCompress += listOf("wav")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // No runtime third-party libraries: the app uses only the Android SDK
    // (HttpURLConnection + org.json) and the Kotlin standard library.
    // Firebase is reached through its official REST APIs, so no Firebase
    // SDK is needed at runtime.
    testImplementation("junit:junit:4.13.2")
    // Real org.json for local unit tests only (the android.jar stub throws).
    testImplementation("org.json:json:20240303")
}

// نغمة الإشعار: الملف الثنائي notification_tone.wav لا يمر عبر موصل
// GitHub النصي، لذا تُحفظ نسخته المشفرة Base64 في
// notification_tone.wav.b64 وتُولَّد منه نسخة مطابقة بايتًا ببايت
// في res/raw قبل دمج الموارد، فيصل الملف نفسه داخل APK.
val notificationToneB64 = layout.projectDirectory.file("notification_tone.wav.b64")
val notificationToneWav =
    layout.projectDirectory.file("src/main/res/raw/notification_tone.wav")
val generateNotificationTone by tasks.registering {
    inputs.file(notificationToneB64)
    outputs.file(notificationToneWav)
    doLast {
        val bytes = java.util.Base64.getMimeDecoder()
            .decode(notificationToneB64.asFile.readText())
        val out = notificationToneWav.asFile
        out.parentFile.mkdirs()
        if (!out.exists() || !out.readBytes().contentEquals(bytes)) {
            out.writeBytes(bytes)
        }
    }
}
tasks.matching {
    (it.name.startsWith("merge") && it.name.endsWith("Resources")) ||
        (it.name.startsWith("process") && it.name.endsWith("Resources")) ||
        it.name == "preBuild"
}.configureEach { dependsOn(generateNotificationTone) }
