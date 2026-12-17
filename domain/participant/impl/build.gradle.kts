plugins {
    id("setry.kotlin.library")
}

dependencies {
    implementation(project(":domain:participant:api"))

    testImplementation(libs.junit)
}
