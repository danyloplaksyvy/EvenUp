plugins {
    id("setry.android.compose.library")
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(libs.androidx.navigation3.ui)
    implementation(project(":core:auth:api"))
    implementation(project(":core:designsystem:api"))
    implementation(project(":core:navigation:api"))
    implementation(project(":core:push:api"))
    implementation(project(":data:account:api"))
    implementation(project(":data:expense-input:api"))
    implementation(project(":domain:balance:api"))
    implementation(project(":domain:account:api"))
    implementation(project(":domain:social:api"))
    implementation(project(":feature:account:api"))
    implementation(project(":feature:friends:api"))
    implementation(project(":feature:expense-flow:api"))
    implementation(project(":feature:subscription:api"))
    implementation(project(":core:datastore:api"))
    implementation(project(":data:entitlement:api"))
    implementation(project(":domain:entitlement:api"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.hilt.android)
    implementation(libs.kotlinx.coroutines.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
