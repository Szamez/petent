import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("app.cash.paparazzi")
}
// Klucz podpisu leży poza repozytorium; bez niego buduje się tylko wersja debug.
val klucz = Properties().apply { rootProject.file("klucz.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
android {
    namespace = "petent"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "io.github.szamez.petent"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }
    signingConfigs {
        if (klucz.isNotEmpty()) create("wydanie") {
            storeFile = file(klucz.getProperty("plik")); storePassword = klucz.getProperty("haslo"); keyAlias = klucz.getProperty("alias"); keyPassword = klucz.getProperty("haslo")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("wydanie")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    sourceSets["main"].assets.directories.add(layout.buildDirectory.dir("dane").get().asFile.path)
    testOptions { unitTests.all { it.maxHeapSize = "1800m"; it.setForkEvery(1) } }
    androidResources { noCompress += "webp" }
}
// Dane z repozytorium trafiają do APK, więc aplikacja działa od razu i bez internetu.
val kopiujDane by tasks.registering(Sync::class) { from(rootProject.file("dane")) { exclude("stan.json") }; into(layout.buildDirectory.dir("dane/dane")) }
tasks.named("preBuild") { dependsOn(kopiujDane) }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation("junit:junit:4.13.2")
}
