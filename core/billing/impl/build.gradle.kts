plugins {
    id("setry.android.library")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(project(":core:billing:api"))
    implementation(libs.kotlinx.coroutines.android)
    // Phase 7e: Google Play purchases through RevenueCat (approved with the Phase 7 plan).
    implementation(libs.revenuecat.purchases)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
