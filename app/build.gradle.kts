import com.android.build.api.dsl.ApplicationExtension
import java.net.URI
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

val hasGoogleServicesConfig = listOf(
    "google-services.json",
    "src/dev/google-services.json",
    "src/staging/google-services.json",
    "src/prod/google-services.json",
).any { file(it).isFile }
fun expectedApplicationId(flavor: String): String = when (flavor) {
    "dev" -> "com.dps.setry.dev"
    "staging" -> "com.dps.setry.staging"
    else -> "com.dps.setry"
}
fun hasGoogleServicesConfigFor(flavor: String): Boolean = listOf(
    file("src/$flavor/google-services.json"),
    file("google-services.json"),
).any { config ->
    config.isFile && config.readText().contains("\"package_name\": \"${expectedApplicationId(flavor)}\"")
}
fun environmentValue(name: String, fallback: String = ""): String =
    providers.gradleProperty(name).orElse(fallback).get()
val devWorkerBaseUrl = environmentValue(
    "SETRY_DEV_WORKER_BASE_URL",
    "https://setry-worker.danyaplaksyvy.workers.dev",
).removeSuffix("/")
val devInviteHost = URI(devWorkerBaseUrl).host

if (hasGoogleServicesConfig) {
    apply(plugin = "com.google.gms.google-services")
    tasks.configureEach {
        val flavor = when {
            name.startsWith("processDev") && name.endsWith("GoogleServices") -> "dev"
            name.startsWith("processStaging") && name.endsWith("GoogleServices") -> "staging"
            name.startsWith("processProd") && name.endsWith("GoogleServices") -> "prod"
            else -> null
        }
        if (flavor != null && !hasGoogleServicesConfigFor(flavor)) {
            enabled = false
        }
    }
}

extensions.configure<ApplicationExtension>("android") {
    namespace = "com.dps.setry"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.dps.setry"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["inviteHost"] = "setry.app"
    }

    flavorDimensions += "environment"
    productFlavors {
        create("dev") {
            dimension = "environment"
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            manifestPlaceholders["inviteHost"] = devInviteHost
            buildConfigField("String", "WORKER_BASE_URL", "\"$devWorkerBaseUrl\"")
            buildConfigField("String", "AUTH_WEB_CLIENT_ID", "\"${environmentValue("SETRY_DEV_AUTH_WEB_CLIENT_ID")}\"")
            // Phase 7e: RevenueCat's public Android SDK key (goog_...), from gradle properties, never committed.
            // Empty means PRO can't be bought in this build.
            buildConfigField("String", "REVENUECAT_API_KEY", "\"${environmentValue("SETRY_DEV_REVENUECAT_API_KEY")}\"")
            buildConfigField("boolean", "AUTH_CONFIGURED", hasGoogleServicesConfigFor("dev").toString())
            buildConfigField("boolean", "APP_CHECK_DEBUG", "true")
            // Email + 6-digit code sign-in (Phase 6.1): hidden until the Worker can send from a verified domain.
            buildConfigField(
                "boolean",
                "EMAIL_SIGN_IN_ENABLED",
                environmentValue("SETRY_DEV_EMAIL_SIGN_IN_ENABLED", "false")
                    .toBooleanStrictOrNull()
                    ?.toString()
                    ?: "false",
            )
            buildConfigField(
                "boolean",
                "ACCOUNT_FOUNDATION_ENABLED",
                environmentValue("SETRY_DEV_ACCOUNT_FOUNDATION_ENABLED", "true")
                    .toBooleanStrictOrNull()
                    ?.toString()
                    ?: "false",
            )
            buildConfigField(
                "boolean",
                "FRIENDS_ENABLED",
                environmentValue("SETRY_DEV_FRIENDS_ENABLED", "true")
                    .toBooleanStrictOrNull()
                    ?.toString()
                    ?: "false",
            )
            buildConfigField(
                "boolean",
                "V2_EXPENSES_ENABLED",
                environmentValue("SETRY_DEV_V2_EXPENSES_ENABLED", "true")
                    .toBooleanStrictOrNull()
                    ?.toString()
                    ?: "false",
            )
            buildConfigField(
                "boolean",
                "ACTIVITY_ENABLED",
                environmentValue("SETRY_DEV_ACTIVITY_ENABLED", "true")
                    .toBooleanStrictOrNull()
                    ?.toString()
                    ?: "false",
            )
            buildConfigField("String", "TERMS_URL", "\"https://setry.app/terms\"")
            buildConfigField("String", "PRIVACY_URL", "\"https://setry.app/privacy\"")
            buildConfigField("String", "TERMS_VERSION", "\"2026-07-23\"")
            buildConfigField("String", "PRIVACY_VERSION", "\"2026-07-23\"")
        }
        create("staging") {
            dimension = "environment"
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            manifestPlaceholders["inviteHost"] = "setry.app"
            buildConfigField("String", "WORKER_BASE_URL", "\"https://staging-api.setry.app\"")
            buildConfigField("String", "AUTH_WEB_CLIENT_ID", "\"${environmentValue("SETRY_STAGING_AUTH_WEB_CLIENT_ID")}\"")
            // Phase 7e: RevenueCat's public Android SDK key (goog_...), from gradle properties, never committed.
            // Empty means PRO can't be bought in this build.
            buildConfigField("String", "REVENUECAT_API_KEY", "\"${environmentValue("SETRY_STAGING_REVENUECAT_API_KEY")}\"")
            buildConfigField("boolean", "AUTH_CONFIGURED", hasGoogleServicesConfigFor("staging").toString())
            buildConfigField("boolean", "APP_CHECK_DEBUG", "false")
            buildConfigField("boolean", "ACCOUNT_FOUNDATION_ENABLED", "false")
            buildConfigField("boolean", "EMAIL_SIGN_IN_ENABLED", "false")
            buildConfigField("boolean", "FRIENDS_ENABLED", "false")
            buildConfigField("boolean", "V2_EXPENSES_ENABLED", "false")
            buildConfigField("boolean", "ACTIVITY_ENABLED", "false")
            buildConfigField("String", "TERMS_URL", "\"https://setry.app/terms\"")
            buildConfigField("String", "PRIVACY_URL", "\"https://setry.app/privacy\"")
            buildConfigField("String", "TERMS_VERSION", "\"disabled\"")
            buildConfigField("String", "PRIVACY_VERSION", "\"disabled\"")
        }
        create("prod") {
            dimension = "environment"
            manifestPlaceholders["inviteHost"] = "setry.app"
            buildConfigField("String", "WORKER_BASE_URL", "\"https://api.setry.app\"")
            buildConfigField("String", "AUTH_WEB_CLIENT_ID", "\"${environmentValue("SETRY_PROD_AUTH_WEB_CLIENT_ID")}\"")
            // Phase 7e: RevenueCat's public Android SDK key (goog_...), from gradle properties, never committed.
            // Empty means PRO can't be bought in this build.
            buildConfigField("String", "REVENUECAT_API_KEY", "\"${environmentValue("SETRY_PROD_REVENUECAT_API_KEY")}\"")
            buildConfigField("boolean", "AUTH_CONFIGURED", hasGoogleServicesConfigFor("prod").toString())
            buildConfigField("boolean", "APP_CHECK_DEBUG", "false")
            buildConfigField("boolean", "ACCOUNT_FOUNDATION_ENABLED", "false")
            buildConfigField("boolean", "EMAIL_SIGN_IN_ENABLED", "false")
            buildConfigField("boolean", "FRIENDS_ENABLED", "false")
            buildConfigField("boolean", "V2_EXPENSES_ENABLED", "false")
            buildConfigField("boolean", "ACTIVITY_ENABLED", "false")
            buildConfigField("String", "TERMS_URL", "\"https://setry.app/terms\"")
            buildConfigField("String", "PRIVACY_URL", "\"https://setry.app/privacy\"")
            buildConfigField("String", "TERMS_VERSION", "\"disabled\"")
            buildConfigField("String", "PRIVACY_VERSION", "\"disabled\"")
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(project(":core:camera:api"))
    implementation(project(":core:camera:impl"))
    implementation(project(":core:datastore:api"))
    implementation(project(":core:datastore:impl"))
    implementation(project(":core:designsystem:api"))
    implementation(project(":core:designsystem:impl"))
    implementation(project(":core:navigation:api"))
    implementation(project(":core:navigation:impl"))
    implementation(project(":core:network:api"))
    implementation(project(":core:network:impl"))
    implementation(project(":core:speech:api"))
    implementation(project(":core:speech:impl"))
    implementation(project(":core:auth:api"))
    implementation(project(":core:auth:impl"))
    implementation(project(":core:push:api"))
    implementation(project(":core:push:impl"))
    implementation(project(":core:database:api"))
    implementation(project(":core:database:impl"))
    implementation(project(":data:account:api"))
    implementation(project(":data:account:impl"))
    implementation(project(":data:social:api"))
    implementation(project(":data:social:impl"))
    implementation(project(":data:activity:api"))
    implementation(project(":data:activity:impl"))
    implementation(project(":data:balance:api"))
    implementation(project(":data:balance:impl"))
    implementation(project(":data:group:api"))
    implementation(project(":data:group:impl"))
    implementation(project(":data:entitlement:api"))
    implementation(project(":data:entitlement:impl"))
    implementation(project(":core:billing:api"))
    implementation(project(":core:billing:impl"))
    implementation(project(":data:expense:impl"))
    implementation(project(":data:expense:api"))
    implementation(project(":data:participant:api"))
    implementation(project(":data:participant:impl"))
    implementation(project(":data:receipt:api"))
    implementation(project(":data:receipt:impl"))
    implementation(project(":data:sharing:api"))
    implementation(project(":data:sharing:impl"))
    implementation(project(":data:expense-input:api"))
    implementation(project(":data:expense-input:impl"))
    implementation(project(":domain:expense:impl"))
    implementation(project(":domain:participant:impl"))
    implementation(project(":domain:receipt:impl"))
    implementation(project(":domain:sharing:api"))
    implementation(project(":domain:sharing:impl"))
    implementation(project(":domain:expense-input:api"))
    implementation(project(":domain:expense-input:impl"))
    implementation(project(":domain:account:api"))
    implementation(project(":domain:account:impl"))
    implementation(project(":domain:social:api"))
    implementation(project(":domain:social:impl"))
    implementation(project(":domain:activity:api"))
    implementation(project(":domain:activity:impl"))
    implementation(project(":domain:balance:api"))
    implementation(project(":domain:balance:impl"))
    implementation(project(":domain:group:api"))
    implementation(project(":domain:group:impl"))
    implementation(project(":domain:entitlement:api"))
    implementation(project(":domain:entitlement:impl"))
    implementation(project(":feature:account:api"))
    implementation(project(":feature:account:impl"))
    implementation(project(":feature:friends:api"))
    implementation(project(":feature:friends:impl"))
    implementation(project(":feature:activity:api"))
    implementation(project(":feature:activity:impl"))
    implementation(project(":feature:home:api"))
    implementation(project(":feature:home:impl"))
    implementation(project(":feature:subscription:api"))
    implementation(project(":feature:subscription:impl"))
    implementation(project(":feature:groups:api"))
    implementation(project(":feature:groups:impl"))
    implementation(project(":feature:expense-flow:api"))
    implementation(project(":feature:expense-flow:impl"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.hilt.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    ksp(libs.hilt.compiler)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
