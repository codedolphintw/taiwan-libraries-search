import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 新北直連 API 的簽章常數不進 git：寫在 local.properties（ntpc.signKey=…、ntpc.signIv=…）。
// 沒填也能編譯，只是新北改用背景網頁讀取。
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun localProp(name: String) = (localProps.getProperty(name) ?: "").replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "tw.codedolphin.tls"
    compileSdk = 35

    defaultConfig {
        applicationId = "tw.codedolphin.tls"
        minSdk = 29
        targetSdk = 35
        versionCode = 15
        versionName = "1.14"
        buildConfigField("String", "NTPC_SIGN_KEY", "\"${localProp("ntpc.signKey")}\"")
        buildConfigField("String", "NTPC_SIGN_IV", "\"${localProp("ntpc.signIv")}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    // 正式版簽章：金鑰和密碼寫在專案根目錄的 keystore.properties（不進 git）。
    // 沒有這個檔案時，assembleRelease 會產生未簽章的 app-release-unsigned.apk。
    val ksFile = rootProject.file("keystore.properties")
    if (ksFile.exists()) {
        val ks = Properties().apply { ksFile.inputStream().use { load(it) } }
        signingConfigs {
            create("release") {
                storeFile = rootProject.file(ks.getProperty("storeFile"))
                storePassword = ks.getProperty("storePassword")
                keyAlias = ks.getProperty("keyAlias")
                keyPassword = ks.getProperty("keyPassword")
            }
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// App 只用 Android 系統內建的 API（HttpURLConnection、org.json、WebView），不需要第三方套件；JUnit 只用來跑本機測試
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

tasks.withType<Test>().configureEach {
    // LIVE=1 時才跑連線到各館的實測（LiveTest），平常只跑本機測試
    environment("LIVE", System.getenv("LIVE") ?: "")
    testLogging { showStandardStreams = true }
    outputs.upToDateWhen { false }
}
