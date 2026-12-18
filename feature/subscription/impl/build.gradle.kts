plugins {
    id("setry.android.compose.library")
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) } }

dependencies {
    implementation(project(":core:billing:api"))
    implementation(project(":core:designsystem:api"))
    implementation(project(":core:model"))
    implementation(project(":core:navigation:api"))
    implementation(project(":data:account:api"))
    implementation(project(":data:entitlement:api"))
    implementation(project(":domain:account:api"))
    implementation(project(":domain:entitlement:api"))
    implementation(project(":feature:subscription:api"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.hilt.android)
    implementation(libs.kotlinx.coroutines.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
