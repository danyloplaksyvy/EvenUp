plugins {
    id("setry.kotlin.library")
}

dependencies {
    api(project(":core:model"))
    api(project(":domain:entitlement:api"))
    api(libs.kotlinx.coroutines.android)
}
