plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.bxb.blackbox"
    compileSdk = 37

    defaultConfig {
        // Store Listing Title: "BXB Vault: Offline Storage" · Replace with your final studio package ID (e.g. com.<studio>.bxbvault) prior to initial store upload.
        applicationId = "com.bxb.blackbox"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("consumer") {
            dimension = "distribution"
            buildConfigField("Boolean", "IS_ENTERPRISE", "false")
            buildConfigField("Boolean", "SUPPORT_BILLING_ENABLED", "true")
            buildConfigField("String", "BRAND_PRODUCT_NAME", "\"BXB Vault\"")
            buildConfigField("String", "BRAND_COMPANY_NAME", "\"BxB Labs\"")
        }
        create("enterprise") {
            dimension = "distribution"
            applicationIdSuffix = ".enterprise"
            buildConfigField("Boolean", "IS_ENTERPRISE", "true")
            buildConfigField("Boolean", "SUPPORT_BILLING_ENABLED", "false")
            buildConfigField("String", "BRAND_PRODUCT_NAME", "\"BXB Enterprise\"")
            buildConfigField("String", "BRAND_COMPANY_NAME", "\"BxB Labs\"")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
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
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core-crypto"))
    implementation(project(":core-cards"))
    implementation(project(":core-vault"))
    implementation(project(":feature-scan"))
    implementation(project(":feature-nfc"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.profileinstaller)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.serialization.json)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Play Billing is isolated strictly to consumer builds; enterprise flavor stays 100% Play-Billing-free.
    "consumerImplementation"(libs.play.billing.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
