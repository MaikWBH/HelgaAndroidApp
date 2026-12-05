plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

// Gemeinsamer Vertrag zwischen Handy-App (:app) und Uhr-App (:wear): Data-Layer-Pfade,
// Datenmodell und JSON-Codec. Reines Kotlin + org.json, keine Compose-/Hilt-/Room-Abhängigkeit.
android {
    namespace = "com.helga.android.wearprotocol"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    sourceSets {
        getByName("main") { kotlin.srcDirs("src/main/kotlin") }
        getByName("test") { kotlin.srcDirs("src/test/kotlin") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation(libs.junit4)
    // org.json steckt im Android-Framework, in JVM-Unit-Tests aber nur als Stub — echte Implementierung.
    testImplementation(libs.org.json)
}
