import java.util.Properties

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
// The personal build must keep the certificate of the first installation or Android refuses the
// update. Point `velo.keystore` in local.properties (or VELO_KEYSTORE) at that debug keystore;
// without it, this machine's own debug keystore is used.
val veloKeystore: String? = rootProject.file("local.properties").takeIf { it.isFile }
    ?.let { file -> Properties().apply { file.inputStream().use { load(it) } }.getProperty("velo.keystore") }
    ?: System.getenv("VELO_KEYSTORE")
android {
    namespace = "com.alberto.velo"
    testBuildType = "release"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.alberto.velo"
        minSdk = 29
        targetSdk = 36
        versionCode = 9
        versionName = "0.4.4"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; buildConfig = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.10" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
    signingConfigs { getByName("debug") { veloKeystore?.let { path ->
        storeFile = file(path).also { require(it.isFile) { "velo.keystore no existe: $path" } }
    } } }
    buildTypes { getByName("release") {
        signingConfig = signingConfigs.getByName("debug")
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    } }
}
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation("androidx.compose.ui:ui:1.6.8")
    implementation("androidx.compose.foundation:foundation:1.6.8")
    implementation("androidx.compose.animation:animation:1.6.8")
    implementation("androidx.compose.material3:material3:1.2.1")
    implementation("androidx.compose.material:material-icons-extended:1.6.8")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.paging:paging-compose:3.3.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestCompileOnly("com.google.errorprone:error_prone_annotations:2.28.0")
}
