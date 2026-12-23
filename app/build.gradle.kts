plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val qa = System.getenv("TEACHER_QA") == "1"
val signingPath = System.getenv("TEACHER_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val signingPassword = System.getenv("TEACHER_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }

android {
    namespace = "ru.teacher.helper"
    compileSdk = 34
    ndkVersion = "27.2.12479018"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    defaultConfig {
        applicationId = "ru.teacher.helper"
        minSdk = 26
        targetSdk = 34
        versionCode = runNumber
        versionName = "1.0.$runNumber"
        manifestPlaceholders["appLabel"] = if (qa) "TeacherHelper QA" else "Помощник учителя"
        // Сборка запоминает коммит и репозиторий, из которых сделана
        buildConfigField("String", "GIT_SHA", "\"${System.getenv("GITHUB_SHA") ?: "local"}\"")
        buildConfigField("String", "DEFAULT_REPO", "\"${if (qa) "" else (System.getenv("GITHUB_REPOSITORY") ?: "")}\"")
    }

    signingConfigs {
        if (!qa && signingPath != null && signingPassword != null) {
            create("fixed") {
                storeFile = file(signingPath)
                storePassword = signingPassword
                keyAlias = System.getenv("TEACHER_KEY_ALIAS") ?: "key"
                keyPassword = System.getenv("TEACHER_KEY_PASSWORD") ?: signingPassword
                storeType = "pkcs12"
            }
        }
    }

    buildTypes {
        debug {
            if (qa) {
                applicationIdSuffix = ".qa"
                versionNameSuffix = "-qa"
            } else if (signingPath != null && signingPassword != null) {
                signingConfig = signingConfigs.getByName("fixed")
            }
        }
        release {
            if (!qa && signingPath != null && signingPassword != null) {
                signingConfig = signingConfigs.getByName("fixed")
            }
            isMinifyEnabled = false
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
    kotlinOptions { jvmTarget = "17" }

    // словари читаются прямо из APK, поэтому не сжимаем
    androidResources { noCompress += listOf("txt", "gguf") }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
}
