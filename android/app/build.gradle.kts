plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.camerameasure"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.camerameasure"
        minSdk = 26
        targetSdk = 36
        versionCode = 22
        versionName = "1.21"
    }

    // A shared test key, so every test build installs over the previous one.
    // It is not a secret and must not be used for a Play Store release.
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    buildFeatures { viewBinding = true }
    testOptions { 
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Set robolectricRepo in your own gradle.properties to use a mirror.
            it.systemProperty("robolectric.dependency.repo.url", providers.gradleProperty("robolectricRepo").getOrElse("https://repo1.maven.org/maven2"))
        }
    }
}

dependencies {
    implementation("com.google.ar:core:1.58.0")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
