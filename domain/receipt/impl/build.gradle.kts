plugins {
    id("setry.kotlin.library")
}

dependencies {
    implementation(project(":domain:receipt:api"))

    testImplementation(libs.junit)
}
