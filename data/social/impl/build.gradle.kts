plugins {
    id("setry.android.library")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:datastore:api"))
    implementation(project(":core:network:api"))
    implementation(project(":data:social:api"))
    implementation(project(":domain:account:api"))
    implementation(project(":domain:social:api"))
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.play.install.referrer)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
}
