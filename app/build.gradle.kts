plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}
android {
    namespace = "app.pdfly"
    compileSdk = 36
    defaultConfig { applicationId = "app.pdfly"; minSdk = 26; targetSdk = 36; versionCode = 3; versionName = "0.1.2" }
    androidResources { localeFilters += listOf("en", "pt-rBR") }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Test key, so that the small version can be installed. The store version needs its own key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    // One APK per processor: nobody downloads native code for another phone.
    splits { abi { isEnable = true; reset(); include("arm64-v8a", "armeabi-v7a", "x86_64"); isUniversalApk = false } }
    packaging { resources.excludes += listOf("org/bouncycastle/pqc/**", "META-INF/*.version", "META-INF/versions/**", "kotlin/**", "DebugProbesKt.bin") }
    testOptions { unitTests.isIncludeAndroidResources = true }
    lint { abortOnError = true; checkDependencies = true; error += listOf("HardcodedText", "MissingTranslation", "ExtraTranslation") }
}
dependencies {
    for (module in listOf(":core:designsystem", ":core:data", ":core:work", ":core:pdf", ":core:vision", ":feature:home", ":feature:tools", ":feature:viewer", ":feature:scanner")) implementation(project(module))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.navsuite)
    implementation(libs.compose.adaptive)
    implementation(libs.compose.icons)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.splash)
    implementation(libs.lifecycle.compose)
    implementation(libs.navigation.compose)
    implementation(libs.hilt.android)
    implementation(libs.hiltx.work)
    ksp(libs.hilt.compiler)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.compose.test)
    testImplementation(libs.pdfbox.android)
    testImplementation(libs.room.runtime)
    debugImplementation(libs.compose.test.manifest)
}
tasks.withType<Test>().configureEach {
    maxParallelForks = 3
    maxHeapSize = "2g"
}
