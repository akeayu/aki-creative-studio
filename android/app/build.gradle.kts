plugins {
    id("com.android.application")
}

android {
    namespace = "com.aki.creativestudio"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.aki.creativestudio"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-dq2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
        }
        getByName("release") {
            isMinifyEnabled = false
            isProfileable = true
            // Local qualification signing only; this is not a release signing identity.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Compile the exact R2 policy implementation from the unchanged JVM prototype.
    sourceSets.getByName("main").java.srcFile(
        "../../prototypes/ucd/src/main/kotlin/com/aki/creative/ucd/RenderResourceCoordinator.kt"
    )

    testOptions {
        animationsDisabled = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")

    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:core:1.7.0")
}
