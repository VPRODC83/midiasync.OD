import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// O Client ID do registro no Microsoft Entra NÃO fica no código.
// Ordem de busca: variável de ambiente MIDIASYNC_CLIENT_ID -> local.properties (midiasync.clientId).
// Se ficar vazio, o usuário informa o seu próprio Client ID na tela de Configurações do app.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val defaultClientId: String =
    System.getenv("MIDIASYNC_CLIENT_ID") ?: localProps.getProperty("midiasync.clientId", "")

// Assinatura de release opcional (CI): só é usada se as variáveis existirem.
val releaseKeystore = System.getenv("MIDIASYNC_KEYSTORE")

android {
    namespace = "app.midiasync.od"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.midiasync.od"
        minSdk = 30          // Android 11+: necessário para a lixeira do sistema (MediaStore.createTrashRequest)
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
        buildConfigField("String", "DEFAULT_CLIENT_ID", "\"$defaultClientId\"")
        manifestPlaceholders["appAuthRedirectScheme"] = "app.midiasync.od"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("MIDIASYNC_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MIDIASYNC_KEY_ALIAS")
                keyPassword = System.getenv("MIDIASYNC_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("net.openid:appauth:0.11.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
