plugins {
    id("setry.kotlin.library")
}

dependencies {
    api(project(":core:model"))
    api(project(":domain:account:api"))
    api(project(":domain:participant:api"))
    api(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
