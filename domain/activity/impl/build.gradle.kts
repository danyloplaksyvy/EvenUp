plugins {
    id("setry.kotlin.library")
}

dependencies {
    implementation(project(":data:activity:api"))
    implementation(project(":domain:activity:api"))
    implementation(libs.javax.inject)

    testImplementation(libs.junit)
}
