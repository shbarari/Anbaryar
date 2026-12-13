plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android { namespace = "com.banichow.anbaryar"; compileSdk = 35
    defaultConfig { applicationId = "com.banichow.anbaryar"; minSdk = 23; targetSdk = 35; versionCode = 1; versionName = "1.0" }
    buildTypes { release { isMinifyEnabled = false; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.webkit:webkit:1.12.1")
    // Offline EAN/UPC decoding on Android; the library is packaged in the APK.
    implementation("com.google.zxing:core:3.5.3")
    // Bundled on-device Latin OCR model; works offline after installation.
    implementation("com.google.mlkit:text-recognition:16.0.1")
}
