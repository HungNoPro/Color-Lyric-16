plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "shop.terramoor.github.io"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.hungnopro.coslrc16"
        minSdk = 34
        targetSdk = 37
        versionCode = 14
        versionName = "1.2.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures { compose = true }

    androidResources {
        // Keep in sync with res/xml/locales_config.xml, including script qualifiers.
        localeFilters += listOf(
            "en", "b+zh+Hans", "b+zh+Hant+HK", "b+zh+Hant+TW",
            "es", "hi", "fr", "pt", "de", "ja", "ru", "ko",
            "it", "nl", "tr", "vi", "th", "in", "ms", "pl",
        )
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("local") {
            dimension = "distribution"
            applicationId = "com.hungnopro.coslrc16"
        }
        create("public") {
            dimension = "distribution"
        }
    }

    buildTypes {
        release {
            isShrinkResources = true
            optimization {
                enable = true
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// Keep local debug/release and public release variants.
androidComponents.beforeVariants { variant ->
    val distribution = variant.productFlavors.single().second
    variant.enable = (distribution == "local" && (variant.buildType == "debug" || variant.buildType == "release")) ||
        (distribution == "public" && variant.buildType == "release")
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.coui.ui)
    implementation(libs.coui.preference)
    implementation(libs.coui.kit)
    implementation(libs.coui.kit.icons)
    compileOnly(libs.xposed.api)
    implementation(libs.xposed.service)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
