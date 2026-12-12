plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.openfolio"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.openfolio"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("VERSION_CODE") as? String)?.toIntOrNull()
            ?: System.getenv("VERSION_CODE")?.toIntOrNull()
            ?: 2
        versionName = (project.findProperty("VERSION_NAME") as? String)?.takeIf { it.isNotBlank() }
            ?: System.getenv("VERSION_NAME")?.takeIf { it.isNotBlank() }
            ?: "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    signingConfigs {
        create("release") {
            // Prefer explicit RELEASE_STORE_FILE (kept outside workspace in CI), then fallback paths.
            val configuredStorePath = (project.findProperty("RELEASE_STORE_FILE") as? String)
                ?.takeIf { it.isNotBlank() }
                ?: System.getenv("RELEASE_STORE_FILE")?.takeIf { it.isNotBlank() }
            val keystoreFile = listOfNotNull(
                configuredStorePath?.let(::file),
                file("release.keystore"),
                rootProject.file("app/release.keystore"),
                rootProject.file("release.keystore"),
            ).firstOrNull { it.exists() }

            if (keystoreFile != null) {
                storeFile = keystoreFile

                // Safely read from project properties or environment variables
                storePassword = (project.findProperty("RELEASE_STORE_PASSWORD") as? String)
                    ?: System.getenv("RELEASE_STORE_PASSWORD")
                    ?: (project.findProperty("KEYSTORE_PASSWORD") as? String)
                    ?: System.getenv("KEYSTORE_PASSWORD")
                keyAlias = (project.findProperty("RELEASE_KEY_ALIAS") as? String)
                    ?: System.getenv("RELEASE_KEY_ALIAS")
                    ?: (project.findProperty("KEY_ALIAS") as? String)
                    ?: System.getenv("KEY_ALIAS")
                keyPassword = (project.findProperty("RELEASE_KEY_PASSWORD") as? String)
                    ?: System.getenv("RELEASE_KEY_PASSWORD")
                    ?: (project.findProperty("KEY_PASSWORD") as? String)
                    ?: System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            
            // Only attach the release signing config if the keystore exists; fail loudly for release packaging tasks if missing
            val releaseSigning = signingConfigs.getByName("release")
            val isReleasePackagingTask = gradle.startParameter.taskNames.any { task ->
                task.contains("assembleRelease", ignoreCase = true) ||
                    task.contains("bundleRelease", ignoreCase = true) ||
                    task.contains("publish", ignoreCase = true)
            }
            if (releaseSigning.storeFile?.exists() == true) {
                if (isReleasePackagingTask && (
                        releaseSigning.storePassword.isNullOrBlank() ||
                            releaseSigning.keyAlias.isNullOrBlank() ||
                            releaseSigning.keyPassword.isNullOrBlank()
                        )
                ) {
                    throw org.gradle.api.GradleException(
                        "Release signing credentials are incomplete for release packaging.",
                    )
                }
                signingConfig = releaseSigning
            } else if (isReleasePackagingTask) {
                throw org.gradle.api.GradleException(
                    "Release signing keystore not found for release packaging.",
                )
            }
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":finance-engine"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.sqlcipher)
    implementation(libs.hilt.android)
    implementation(libs.pdfbox.android)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.biometric)

    ksp(libs.androidx.room.compiler)
    ksp(libs.hilt.android.compiler)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.mockito.kotlin)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}