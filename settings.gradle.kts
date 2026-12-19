pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    versionCatalogs {
        create("zygiskLibs") { from(files("zygisk/gradle/libs.versions.toml")) }
    }
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "WSPosed"

// :app is the manager APK; :module is the Magisk module (with its
// Android bootstrap) that exports its compiled contents; :patcher is the on-device DEX engine
// shipped inside the module as patcher.jar. buildSrc holds shared build logic.
include(":app", ":baselineprofile", ":lint-rules")
include(":module")
include(":patcher")
project(":module").projectDir = file("zygisk/module")
project(":patcher").projectDir = file("zygisk/patcher")
includeBuild("zygisk/buildSrc") {
    name = "wear-build-logic"
}
