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

// نغمة الإشعار: ملف WAV ثنائي لا يمر عبر موصل GitHub النصي، لذا
// يُولَّد تركيبيًا من نص فقط إلى src/main/res/raw؛ يُكتب وقت تهيئة
// البناء حتى تراه مهام تحليل الموارد، وتعيد مهمة
// generateNotificationTone توليده قبل preBuild ومهام الموارد،
// فيبنيه GitHub Actions داخل APK بوصفه R.raw.notification_tone
// دون دفع الملف الثنائي نفسه.
// أربيجو: 523.25، 659.25، 783.99، 1046.50، 783.99، 1046.50 هرتز
// عند 0، 0.18، 0.36، 0.54، 0.85، 1.05 ثانية؛ المدة 2.2 ثانية،
// 44100Hz أحادي 16-bit، موجات جيبية بتوافقيات وغلاف exp(-3.2t).
fun writeNotificationTone(toneFile: java.io.File) {
    val sampleRate = 44100
    val frameCount = (sampleRate * 2.2).toInt()
    val notes = listOf(
        0.0 to 523.25,
        0.18 to 659.25,
        0.36 to 783.99,
        0.54 to 1046.50,
        0.85 to 783.99,
        1.05 to 1046.50
    )
    val harmonics = listOf(1 to 0.42, 2 to 0.15, 3 to 0.05)
    val dataSize = frameCount * 2
    toneFile.parentFile.mkdirs()
    java.io.DataOutputStream(
        java.io.BufferedOutputStream(java.io.FileOutputStream(toneFile))
    ).use { out ->
        fun writeIntLE(value: Int) {
            out.write(value and 0xff)
            out.write((value shr 8) and 0xff)
            out.write((value shr 16) and 0xff)
            out.write((value shr 24) and 0xff)
        }
        fun writeShortLE(value: Int) {
            out.write(value and 0xff)
            out.write((value shr 8) and 0xff)
        }
        out.writeBytes("RIFF")
        writeIntLE(36 + dataSize)
        out.writeBytes("WAVE")
        out.writeBytes("fmt ")
        writeIntLE(16)
        writeShortLE(1)
        writeShortLE(1)
        writeIntLE(sampleRate)
        writeIntLE(sampleRate * 2)
        writeShortLE(2)
        writeShortLE(16)
        out.writeBytes("data")
        writeIntLE(dataSize)
        for (frame in 0 until frameCount) {
            val t = frame.toDouble() / sampleRate
            var sample = 0.0
            for ((start, frequency) in notes) {
                val dt = t - start
                if (dt >= 0.0) {
                    val envelope = kotlin.math.exp(-3.2 * dt)
                    for ((harmonic, amplitude) in harmonics) {
                        sample += amplitude * envelope * kotlin.math.sin(
                            2.0 * kotlin.math.PI * frequency * harmonic * dt
                        )
                    }
                }
            }
            val pcm = (sample.coerceIn(-1.0, 1.0) * 32767.0).toInt()
            writeShortLE(pcm)
        }
    }
}
val notificationToneFile = layout.projectDirectory
    .file("src/main/res/raw/notification_tone.wav").asFile
writeNotificationTone(notificationToneFile)
val generateNotificationTone by tasks.registering {
    outputs.file(notificationToneFile)
    outputs.upToDateWhen { false }
    doLast { writeNotificationTone(notificationToneFile) }
}
tasks.matching {
    it.name == "preBuild" ||
        it.name.endsWith("Resources") ||
        it.name.contains("LocalResources") ||
        it.name.contains("SourceSetPaths")
}.configureEach { dependsOn(generateNotificationTone) }
