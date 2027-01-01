plugins {
    id("com.android.test")
    id("androidx.baselineprofile")
}

android {
    namespace = "org.lsposed.manager.baselineprofile"
    compileSdk = 37
    compileSdkMinor = 1
    buildToolsVersion = "37.0.0"
    targetProjectPath = ":app"

    defaultConfig {
        minSdk = 28
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.test.runner)
    implementation(libs.junit)
}
