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
        versionCode = 16
        versionName = "1.8.0"
        ndk { abiFilters += (findProperty("abi") as String? ?: "arm64-v8a,armeabi-v7a").split(",") }   // -Pabi=x86 do próby na emulatorze
    }
    signingConfigs {
        if (klucz.isNotEmpty()) create("wydanie") {
            storeFile = file(klucz.getProperty("plik")); storePassword = klucz.getProperty("haslo"); keyAlias = klucz.getProperty("alias"); keyPassword = klucz.getProperty("haslo")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true; isShrinkResources = true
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
// Obrazy rzadszych druków zostają w sieci: telefon pobiera je przy pierwszym otwarciu.
val zSieci: Set<String> by lazy { ((groovy.json.JsonSlurper().parse(rootProject.file("dane/indeks.json")) as Map<*, *>)["dokumenty"] as List<*>).map { it as Map<*, *> }.filter { it["zSieci"] == true }.map { it["id"] as String }.toSet() }
val kopiujDane by tasks.registering(Sync::class) { from(rootProject.file("dane")) { exclude("stan.json"); exclude { it.name.endsWith(".webp") && it.name.replace(Regex("-\\d+-[0-9a-f]{8}\\.webp$"), "") in zSieci } }; into(layout.buildDirectory.dir("dane/dane")) }
tasks.named("preBuild") { dependsOn(kopiujDane) }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("org.maplibre.gl:android-sdk-opengl:13.8.1")   // wersja domyślna wymaga Vulkana i na telefonie bez niego zamyka aplikację
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation("junit:junit:4.13.2")
}
