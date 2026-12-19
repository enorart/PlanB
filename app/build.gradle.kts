import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // Contenu affiché par chaque widget, enregistré en JSON (widget/WidgetContent).
    alias(libs.plugins.kotlin.serialization)
}

// La clé API PRIM n'est PAS dans l'application : chaque utilisateur saisit la sienne (onboarding, Paramètres),
// gardée chiffrée sur son téléphone. local.properties (prim.apiKey) ne sert qu'aux scripts du développeur.

// Clé de signature de la version release : fichier .jks HORS du dépôt, chemin et mots de passe dans
// local.properties (jamais commité). Sans ces lignes, la release est construite sans signature.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val releaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .associateWith { localProperties.getProperty("release.$it")?.trim() }
    .takeIf { values -> values.values.all { !it.isNullOrEmpty() } }

// Sans clé de signature, la release serait construite sans signature, sans erreur : APK impossible à installer,
// bundle refusé par le Play Store. On arrête plutôt la construction avec un message clair.
if (releaseSigning == null) {
    tasks.matching { it.name == "bundleRelease" || it.name == "assembleRelease" }.configureEach {
        doFirst {
            throw GradleException(
                "Clé de signature release absente : ajouter release.storeFile, release.storePassword, " +
                    "release.keyAlias et release.keyPassword dans local.properties (voir le README).",
            )
        }
    }
}

android {
    // namespace = paquet du code (R, classes Kotlin) ; applicationId = identité de l'app sur le téléphone et le
    // Play Store. Ici identiques ; seule la debug ajoute le suffixe « .debug ».
    namespace = "fr.enorart.planb"
    compileSdk {
        version = release(37)
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = file(releaseSigning.getValue("storeFile")!!)
                storePassword = releaseSigning.getValue("storePassword")
                keyAlias = releaseSigning.getValue("keyAlias")
                keyPassword = releaseSigning.getValue("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "fr.enorart.planb"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            // Debug et release installables côte à côte, chacune avec ses données.
            applicationIdSuffix = ".debug"
        }
        release {
            if (releaseSigning != null) signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
            // Règles R8 de l'application (constructeurs appelés par réflexion par WorkManager / Room, via Glance).
            proguardFiles("proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    // Langues gardées dans l'app : les textes des bibliothèques (AndroidX…) dans les autres langues sont retirés,
    // pour que tout reste en français, comme l'app. AJOUTER ICI chaque nouvelle langue traduite (ex. "en" avec
    // res/values-en/strings.xml), sinon Gradle retire ses textes sans prévenir.
    androidResources {
        localeFilters += listOf("fr")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":prim"))
    implementation(project(":designsystem"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    // Widget d'écran d'accueil (v2) : justifié dans CLAUDE.md (3 tailles, liste d'options, Material You).
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.core.splashscreen)
    testImplementation(libs.junit)
    // Tests des ViewModels sans émulateur (Dispatchers.setMain).
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}