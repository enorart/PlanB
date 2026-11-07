plugins {
    id("java-library")
    alias(libs.plugins.jetbrains.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}
java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}
kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

dependencies {
    // Appels parallèles aux arrêts (fetchSnapshot). Bibliothèque JVM pure, pas de dépendance Android.
    implementation(libs.kotlinx.coroutines.core)
    // Stockage local des trajets en JSON versionné (config/JourneyConfigCodec).
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
