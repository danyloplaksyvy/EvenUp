plugins {
    id("setry.kotlin.library")
}

dependencies {
    implementation(project(":domain:sharing:api"))

    testImplementation(libs.junit)
}
