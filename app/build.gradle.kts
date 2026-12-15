import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing lives outside the repository. keystore.properties is git-ignored,
// so a fresh clone builds unsigned instead of failing.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseKeystore = keystorePropertiesFile.exists()

android {
    namespace = "id.gerry.gbook"
    // Compose 1.8 and the Telephoto viewer both require compiling against API 35.
    // targetSdk stays at 34 so Android 15 runtime behaviour changes do not land in this release.
    compileSdk = 35
    defaultConfig {
        applicationId = "id.gerry.gbook"
        minSdk = 26
        targetSdk = 34
        versionCode = 76
        versionName = "1.4.4"
        testInstrumentationRunner = "id.gerry.gbook.SentenceInstrumentation"
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 and profileinstaller stay off in this release. Adding a new library or changing
            // reflection-visible models would need a device verification pass, which v1.3.4
            // explicitly skips. Cold-start work is done by moving I/O and binder calls off Main
            // and by keeping the opening icon in the draw phase, so there is no JIT jank to mask.
            isMinifyEnabled = false
            isShrinkResources = false
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures { compose = true }
    packaging { resources { excludes += "META-INF/DEPENDENCIES" } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    // Native selectable reading surface: AppCompatTextView hosts the OS selection stack.
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")
    implementation("androidx.activity:activity-compose:1.8.1")
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // Frozen at the last release; Compose 1.8 no longer publishes it through the BOM.
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.media:media:1.7.0")
    implementation("com.google.code.gson:gson:2.10.1")
    // EPUB content documents are XHTML. Jsoup parses them into a real DOM so the extractor can
    // remove non-reading elements structurally instead of with regular expressions. Java 8
    // bytecode, no Android-incompatible API above minSdk 26.
    implementation("org.jsoup:jsoup:1.24.1")
    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
