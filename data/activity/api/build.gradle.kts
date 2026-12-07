plugins {
    id("setry.kotlin.library")
}

dependencies {
    api(project(":core:model"))
    api(project(":domain:activity:api"))
    api(libs.kotlinx.coroutines.android)
}
