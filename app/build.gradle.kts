plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.custom.doomsdaycloner"
    compileSdk {
        version = release(35)
    }

    defaultConfig {
        applicationId = "com.custom.doomsdaycloner"
        minSdk = 26
        // 34 so the app can be granted "All files access", which the sandbox needs
        // to read Doomsday's shared assets from external storage
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        ndk {
            // Matches standard Android 64-bit & 32-bit game libraries
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            // Required so the virtual engine's native .so hooks extract properly
            useLegacyPackaging = true
        }
    }
}

dependencies {
    // Loads the Bcore-release.aar engine you placed in app/libs/
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    // Required by the Bcore AAR's launcher theme and splash layout
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.kotlinx.coroutines.android)
}
