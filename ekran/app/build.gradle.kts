plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.muhsin.japonyaekrani"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.muhsin.japonyaekrani"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1.0"
    }
    // Sabit imza anahtarı: her derleme aynı imzayı taşır, böylece yeni sürüm eskisinin üstüne kurulur.
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    // Fotoğraflar zaten JPEG; yeniden sıkıştırmaya çalışmasın.
    androidResources { noCompress += listOf("jpg") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
// Bilerek bağımlılıksız: yalnızca Android çerçevesi (org.json + HttpURLConnection).
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // android.jar içindeki org.json testte boş taslak
}
