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

}

// Register the canonical PR #9 scheduler as generated Android source using the AGP Variant API.
// The task copies the single authoritative JVM file; no Android fork or checked-in duplicate exists.
androidComponents {
    onVariants(selector().all()) { variant ->
        val syncR2SchedulerSource = tasks.register<org.gradle.api.tasks.Copy>(
            "syncR2SchedulerSource${variant.name.replaceFirstChar { it.uppercase() }}"
        ) {
            from(file("../../prototypes/ucd/src/main/kotlin")) {
                include("com/aki/creative/ucd/RenderResourceCoordinator.kt")
            }
            into(layout.buildDirectory.dir("generated/r2-scheduler/${variant.name}"))
        }
        variant.sources.java?.addGeneratedSourceDirectory(syncR2SchedulerSource) {
            it.destinationDirectory
        }
    }
}

android {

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
