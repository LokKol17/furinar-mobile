plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// A chave de quem publica fica fora do repositório (docs/PUBLICAR.md)
val chave = providers.environmentVariable("FURINAR_CHAVE").orNull?.takeIf { it.isNotBlank() }

android {
    namespace = "furinar"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "io.github.lokkol17.furinar"
        minSdk = 26
        targetSdk = 36
        versionCode = 13
        versionName = "0.7.8"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    androidResources { generateLocaleConfig = true }
    if (chave != null) signingConfigs.create("publicada") {
        storeFile = file(chave)
        storePassword = providers.environmentVariable("FURINAR_CHAVE_SENHA").get()
        keyAlias = "furinar"
        keyPassword = storePassword
    }
    buildTypes {
        debug { applicationIdSuffix = ".dev" }
        release {
            // Sem a chave, sai uma prévia: assinada com a de testes e com outro
            // identificador, para não brigar com a versão publicada
            if (chave == null) applicationIdSuffix = ".previa"
            signingConfig = signingConfigs.getByName(if (chave == null) "debug" else "publicada")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    lint { checkReleaseBuilds = false }
}

dependencies {
    implementation(project(":nucleo"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.core.ktx)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.coil.compose)
    implementation(libs.coroutines.android)
}
