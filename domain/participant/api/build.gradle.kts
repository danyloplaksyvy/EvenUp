plugins {
    id("setry.kotlin.library")
}

dependencies {
    api(project(":core:model"))
    testImplementation(libs.junit)
}
