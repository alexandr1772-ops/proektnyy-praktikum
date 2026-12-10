plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val attendanceSource = providers.gradleProperty("attendanceSource").orElse("demo").get()
val attendanceApiUrl = providers.gradleProperty("attendanceApiUrl").orElse("http://10.0.2.2:8000").get()
require(attendanceSource in setOf("demo", "api")) { "attendanceSource must be demo or api" }
require(attendanceApiUrl.none { it in listOf('"', '\\', '\r', '\n') }) { "Invalid attendanceApiUrl" }

android {
    namespace = "ru.attendance.tracker"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.attendance.tracker"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "ATTENDANCE_SOURCE", "\"$attendanceSource\"")
        buildConfigField("String", "ATTENDANCE_API_URL", "\"$attendanceApiUrl\"")
        buildConfigField("boolean", "ALLOW_HTTP", "false")
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "ALLOW_HTTP", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("fast") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            buildConfigField("boolean", "ALLOW_HTTP", "true")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
