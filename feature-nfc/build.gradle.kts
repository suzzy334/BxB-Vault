plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.bxb.feature.nfc"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core-cards"))
    testImplementation(libs.junit)
}
