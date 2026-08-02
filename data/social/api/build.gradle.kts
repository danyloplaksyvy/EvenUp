plugins {
    id("setry.kotlin.library")
}

dependencies {
    api(project(":domain:social:api"))
    api(libs.kotlinx.coroutines.android)
}
