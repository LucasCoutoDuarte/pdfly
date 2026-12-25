plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.serialization)
}
android {
    namespace = "app.pdfly.core.work"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions { unitTests.isIncludeAndroidResources = true }
}
dependencies {
    api(project(":core:data"))
    implementation(project(":core:pdf"))
    implementation(libs.androidx.core)
    implementation(libs.coroutines.android)
    api(libs.work.runtime)
    implementation(libs.hiltx.work)
    ksp(libs.hiltx.compiler)
    testImplementation(libs.work.testing)
    testImplementation(libs.room.runtime)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.coroutines.test)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
}
