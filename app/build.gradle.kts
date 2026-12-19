plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("pl.droidsonroids.pitest") version "0.3.0"
}

pitest {
    targetClasses.set(setOf("app.bina.ocr.core.PersianText"))
    targetTests.set(setOf("app.bina.ocr.core.PersianTextTest"))
    mutationThreshold.set(100)
    coverageThreshold.set(100)
    threads.set(2)
    outputFormats.set(setOf("HTML", "XML"))
    // Exclude VOID_METHOD_CALLS: PIT otherwise removes Kotlin compiler-generated
    // Intrinsics null-check calls, which are not meaningful source-level mutations.
    mutators.set(setOf(
        "CONDITIONALS_BOUNDARY", "INCREMENTS", "INVERT_NEGS", "MATH",
        "NEGATE_CONDITIONALS", "EMPTY_RETURNS", "FALSE_RETURNS",
        "TRUE_RETURNS", "NULL_RETURNS", "PRIMITIVE_RETURNS"
    ))
    timestampedReports.set(false)
}

android {
    namespace = "app.bina.ocr"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.bina.ocr"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 5
        versionName = "0.5.0"
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.compose.ui:ui:1.7.6")
    implementation("androidx.compose.ui:ui-tooling-preview:1.7.6")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.tensorflow:tensorflow-lite:2.17.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.7.6")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.7.6")
    debugImplementation("androidx.compose.ui:ui-tooling:1.7.6")
}
