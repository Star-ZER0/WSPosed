buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("cc.star0.zygisk.wearlspm:wear-build-logic:1.0")
        // AGP supplies built-in Kotlin; align its compiler with the compiler plugins.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(zygiskLibs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.cnwearoverlay) apply false
}

tasks.wrapper {
    jarFile = file("manager/gradle/wrapper/gradle-wrapper.jar")
    gradleVersion = "9.9.3"
    distributionType = Wrapper.DistributionType.BIN
    distributionSha256Sum = "4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b"
}

tasks.register<Copy>("syncZygiskWrapper") {
    from(tasks.wrapper.map { it.jarFile.parentFile })
    include("gradle-wrapper.jar", "gradle-wrapper.properties")
    into("zygisk/gradle/wrapper")
}

tasks.wrapper { finalizedBy("syncZygiskWrapper") }
