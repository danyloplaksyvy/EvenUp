plugins {
    id("setry.kotlin.library")
}

dependencies {
    implementation(project(":domain:group:api"))
    implementation(libs.javax.inject)

    testImplementation(libs.junit)
}
