plugins {
    id("com.android.application") version "9.4.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.10"
    id("com.google.devtools.ksp") version "2.3.10"
    id("androidx.room") version "2.7.2"
}
val signupUrl = providers.gradleProperty("paisaSignupUrl").orElse("").get()
require(signupUrl.isEmpty() ||
    Regex("https://(forms[.]gle/[A-Za-z0-9_-]+|docs[.]google[.]com/forms/d/e/[A-Za-z0-9_-]+/viewform)").matches(signupUrl)
) { "Set paisaSignupUrl to a public Google Forms responder link." }

android {
    namespace = "org.personalfinance.ledger"
    compileSdk = 37
    defaultConfig {
        applicationId = "org.personalfinance.ledger"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "1.1.0"
        buildConfigField("String", "SIGNUP_URL", "\"$signupUrl\"")
        testInstrumentationRunner = "org.personalfinance.ledger.LedgerSmokeTest"
    }
    buildTypes {
        // Local performance build. Keep the debug identity for upgrades on the owner's phone.
        create("personal") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
        create("rehearsal") {
            initWith(getByName("release"))
            applicationIdSuffix = ".rehearsal"
            versionNameSuffix = "-rehearsal"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
room { schemaDirectory("$projectDir/schemas") }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    testImplementation("junit:junit:4.13.2")
}
