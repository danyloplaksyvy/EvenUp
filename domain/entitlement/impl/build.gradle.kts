plugins {
    id("setry.kotlin.library")
}

dependencies {
    implementation(project(":domain:entitlement:api"))
    implementation(libs.javax.inject)

    testImplementation(libs.junit)
}
