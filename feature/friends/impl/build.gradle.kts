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
    implementation(project(":core:auth:api"))
    implementation(project(":core:designsystem:api"))
    implementation(libs.androidx.activity.compose)
    implementation(project(":core:model"))
    implementation(project(":core:navigation:api"))
    implementation(project(":data:account:api"))
    implementation(project(":data:balance:api"))
    implementation(project(":data:expense-input:api"))
    implementation(project(":data:expense:api"))
    implementation(project(":data:social:api"))
    implementation(project(":domain:account:api"))
    implementation(project(":domain:balance:api"))
    implementation(project(":domain:expense:api"))
    implementation(project(":domain:social:api"))
    implementation(project(":feature:account:api"))
    implementation(project(":feature:friends:api"))
    implementation(project(":feature:expense-flow:api"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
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
