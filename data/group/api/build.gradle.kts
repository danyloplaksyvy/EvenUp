plugins {
    id("setry.kotlin.library")
}

dependencies {
    api(project(":core:model"))
    api(project(":domain:group:api"))
    api(libs.kotlinx.coroutines.android)
}
