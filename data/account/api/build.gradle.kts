plugins {
    id("setry.kotlin.library")
}

dependencies {
    implementation(project(":domain:account:api"))
    implementation(libs.kotlinx.coroutines.android)
}
