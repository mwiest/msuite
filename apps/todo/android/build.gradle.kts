plugins {
    id("msuite.android-app")
}

android {
    namespace = "com.msuite.todo"

    defaultConfig {
        applicationId = "com.msuite.todo"
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            // Inert until minification is turned on; then it keeps the crypto provider (see the file).
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

base {
    archivesName.set("todo")
}

dependencies {
    implementation(project(":apps:todo:shared"))
    implementation(project(":core:relay"))
    implementation(libs.androidx.activity.compose)
    // For the wallpaper color schemes; the same Material 3 the shared UI uses.
    implementation(libs.compose.material3)
    implementation(libs.androidx.documentfile)
    implementation(libs.sqldelight.android.driver)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.zxing.core)
    // The camera half only; it brings ZXing core along, which the encoder uses too (record 0074).
    implementation(libs.zxing.android.embedded)
}
