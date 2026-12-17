plugins {
    id("setry.kotlin.library")
}

dependencies {
    implementation(project(":data:social:api"))
    implementation(project(":domain:social:api"))
    implementation(project(":domain:participant:api"))
    implementation(project(":domain:account:api"))
    implementation(libs.javax.inject)

    testImplementation(libs.junit)
}
