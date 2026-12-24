import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Signature release : lue depuis keystore.properties (jamais versionné).
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Versions : -PmonivieVersion=1.8.0 (Moni-vie) et -PmonisportVersion=1.0.0 (Moni-sport), sinon celles de gradle.properties
fun versionOf(prop: String) = (findProperty(prop) as String?) ?: "1.0.0"
fun codeOf(v: String) = v.split(".").map { it.toInt() }.let { (a, b, c) -> a * 10000 + b * 100 + c }

android {
    namespace = "app.monivie"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Health Connect est intégré à Android à partir d'Android 14
        minSdk = 28
        targetSdk = 36
        // Cartes (MapLibre, code natif) : téléphones ARM 64 et 32 bits, et x86_64 (émulateurs, Chromebook)
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        // Classement public (serveur TmzVQS/Podium) ; vide = pas encore en service
        val podium = (findProperty("moniviePodiumUrl") as String?).orEmpty()
        buildConfigField("String", "PODIUM_URL", "\"$podium\"")
    }

    // Deux applis, un seul code : Moni-vie (santé) et Moni-sport (sorties GPS, cartes, partage)
    flavorDimensions += "edition"
    productFlavors {
        create("vie") {
            dimension = "edition"
            applicationId = "app.monivie"
            versionName = versionOf("monivieVersion")
            versionCode = codeOf(versionName!!)
            buildConfigField("String", "UPDATE_REPO", "\"${(findProperty("monivieUpdateRepo") as String?).orEmpty()}\"")
        }
        create("sport") {
            dimension = "edition"
            applicationId = "app.monisport"
            versionName = versionOf("monisportVersion")
            versionCode = codeOf(versionName!!)
            buildConfigField("String", "UPDATE_REPO", "\"${(findProperty("monisportUpdateRepo") as String?).orEmpty()}\"")
        }
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    // Un APK par architecture en plus de l'universel (seulement si -PabiSplits=true, pour la publication de Moni-sport) :
    // la mise à jour intégrée prend celui du téléphone, deux fois plus léger que l'universel (cartes natives)
    splits {
        abi {
            isEnable = findProperty("abiSplits") == "true"
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["transferPermission"] = "app.monivie.permission.TRANSFERT.debug"
        }
        release {
            manifestPlaceholders["transferPermission"] = "app.monivie.permission.TRANSFERT"
            // R8 : retire le code et les icônes inutilisés (APK bien plus léger)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // Moni-sport : interface de l'appli BRouter (itinéraires hors ligne)
        aidl = true
    }

    packaging {
        resources {
            excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver3:${libs.versions.okhttp.get()}")
    coreLibraryDesugaring(libs.android.desugar)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.zxing.core)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.core.ktx)
    implementation(libs.okhttp)
    implementation(libs.coroutines.android)
    implementation(libs.health.connect)
    implementation(libs.work.runtime)
    // Cartes : seulement dans Moni-sport
    "sportImplementation"(libs.maplibre)
}
