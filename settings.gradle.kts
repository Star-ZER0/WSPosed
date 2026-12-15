pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("manager/gradle/libs.versions.toml")) }
        create("zygiskLibs") { from(files("zygisk/gradle/libs.versions.toml")) }
    }
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "WearLSPosedManager"

// :manager is the Wear OS manager APK; :module is the Magisk module (with its
// Android bootstrap) that packages it; :patcher is the on-device DEX engine
// shipped inside the module as patcher.jar. buildSrc holds shared build logic.
include(":manager")
include(":lint-rules")
project(":lint-rules").projectDir = file("manager/lint-rules")
include(":module")
include(":patcher")
project(":module").projectDir = file("zygisk/module")
project(":patcher").projectDir = file("zygisk/patcher")
includeBuild("zygisk/buildSrc") {
    name = "wear-build-logic"
}
