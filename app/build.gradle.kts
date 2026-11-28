plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.navasgroup.parkinglocevent"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.navasgroup.parkinglocevent"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        base.archivesName.set("parking-location-event_$versionName")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation("com.google.android.gms:play-services-location:21.3.0")
}