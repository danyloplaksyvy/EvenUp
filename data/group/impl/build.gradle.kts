plugins {
    id("setry.android.library")
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:network:api"))
    implementation(project(":core:datastore:api"))
    implementation(project(":data:group:api"))
    implementation(project(":domain:group:api"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
