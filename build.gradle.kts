plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android {
    namespace = "ir.anbaryar.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "ir.anbaryar.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.10.0")
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    // Bundled model: barcode recognition runs locally; no network model download.
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("org.apache.poi:poi-ooxml:5.3.0")
}
