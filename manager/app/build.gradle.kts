@file:Suppress("UnstableApiUsage")

import com.android.build.api.artifact.SingleArtifact
import com.android.tools.profgen.Apk
import com.android.tools.profgen.ArtProfile
import com.android.tools.profgen.MetadataVersion
import com.android.tools.profgen.ObfuscationMap
import com.android.tools.profgen.dumpProfile
import java.util.Properties
import java.util.zip.ZipFile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    id("androidx.baselineprofile")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.lsplugin.apksign)
    alias(libs.plugins.cnwearoverlay)
}

val signProps = providers.fileContents(rootProject.layout.projectDirectory.file("sign.properties")).asText.map { text ->
    Properties().apply { load(text.reader()) }
}.orNull

for (key in listOf("KEYSTORE_FILE", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")) {
    val value = providers.gradleProperty(key).orNull?.takeIf { it.isNotBlank() }
        ?: signProps?.getProperty(key)?.takeIf { it.isNotBlank() }
    if (value != null && !project.hasProperty(key)) {
        project.extra[key] = if (key == "KEYSTORE_FILE") rootProject.file(value).absolutePath else value
    }
}

apksign {
    storeFileProperty = "KEYSTORE_FILE"
    storePasswordProperty = "KEYSTORE_PASSWORD"
    keyAliasProperty = "KEY_ALIAS"
    keyPasswordProperty = "KEY_PASSWORD"
}

base {
    archivesName.set("manager")
}

baselineProfile {
    mergeIntoMain = true
    saveInSrc = true
    automaticGenerationDuringBuild = false
}

fun gitOutput(vararg args: String): String? = runCatching {
    val result = providers.exec {
        workingDir = rootProject.projectDir.parentFile
        isIgnoreExitValue = true
        commandLine("git", *args)
    }
    if (result.result.get().exitValue == 0) result.standardOutput.asText.get().trim().takeIf { it.isNotEmpty() } else null
}.getOrNull()

val resolvedVersionCode = providers.gradleProperty("VERSION_CODE").orNull?.toIntOrNull()
    ?: gitOutput("rev-list", "--count", "HEAD")?.toIntOrNull()
    ?: 1
val resolvedVersionName = providers.gradleProperty("VERSION_NAME").orNull?.takeIf { it.isNotBlank() }
    ?: gitOutput("describe", "--tags", "--exact-match")?.removePrefix("v")
    ?: "0.1.0"
val isPrBuild = providers.gradleProperty("IS_PR_BUILD").orNull?.toBoolean() ?: false
val gitCommit = providers.gradleProperty("GIT_COMMIT").orNull?.takeIf { it.isNotBlank() }
    ?: gitOutput("rev-parse", "--short", "HEAD")
    ?: "unknown"

android {
    namespace = "org.lsposed.manager"
    compileSdk = 37
    compileSdkMinor = 1
    buildToolsVersion = "37.0.0"

    defaultConfig {
        // LSPosed's parasitic manager protocol requires this application ID.
        applicationId = "org.lsposed.manager"
        minSdk = 28
        targetSdk = 37
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName
        buildConfigField("boolean", "IS_PR_BUILD", isPrBuild.toString())
        buildConfigField("String", "GIT_COMMIT", "\"$gitCommit\"")
    }

    // The in-app language picker needs every translation available offline.
    bundle.language.enableSplit = false
    androidResources {
        generateLocaleConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo.include = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = false
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        abortOnError = true
        // The checks job runs full Lint independently of APK assembly.
        checkReleaseBuilds = false
    }

    testOptions.unitTests.isIncludeAndroidResources = true
    testOptions.unitTests.all {
        // Robolectric's native curved-text rendering uses the direct buffer address on JDK 17+.
        it.jvmArgs("--add-opens=java.base/java.nio=ALL-UNNAMED")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "DebugProbesKt.bin"
            excludes += "kotlin-tooling-metadata.json"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    lintChecks(projects.lintRules)
    baselineProfile(projects.baselineprofile)
    implementation(libs.androidx.profileinstaller)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.coil.compose)
    implementation(libs.appiconloader)
    implementation(libs.appiconloader.coil)
    implementation(libs.material.color.utilities)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.navigation3)
    implementation(libs.androidx.wear.compose.ui.tooling)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.commonmark)
    implementation(libs.commonmark.ext.gfm.tables)
    implementation(libs.commonmark.ext.gfm.strikethrough)
    implementation(libs.commonmark.ext.autolink)
    implementation(libs.commonmark.ext.task.list.items)
    implementation(libs.syntaxmp.tokenizer)
    implementation(libs.androidsvg)
    implementation(libs.jsoup)
    implementation(libs.okhttp)
    implementation(libs.okhttp.dnsoverhttps)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}

abstract class VerifyReleaseBaselineProfile : DefaultTask() {
    @get:InputFile
    abstract val apk: RegularFileProperty

    @get:InputFile
    abstract val rules: RegularFileProperty

    @TaskAction
    fun verify() = verifyBaselineProfile(apk.get().asFile, rules.get().asFile)

    private fun verifyBaselineProfile(apk: File, rules: File) {
        val entryPoint = "Lorg/lsposed/manager/ui/activity/MainActivity;->onCreate(Landroid/os/Bundle;)V"
        fun hasStartupRule(lines: Sequence<String>) = lines.any { it.trimStart('H', 'S', 'P') == entryPoint }
        check(rules.useLines { hasStartupRule(it) }) { "Missing MainActivity startup rule in $rules" }

        ZipFile(apk).use { zip ->
            fun readProfile(name: String, magic: String): ArtProfile {
                val entry = checkNotNull(zip.getEntry("assets/dexopt/$name")) { "$apk is missing $name" }
                check(entry.size > 8) { "Empty or truncated $name in $apk" }
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                check(bytes.decodeToString(0, magic.length) == magic) { "Wrong format for $name in $apk" }
                return checkNotNull(ArtProfile(bytes.inputStream()))
            }

            val profile = readProfile("baseline.prof", "pro")
            val metadata = readProfile("baseline.profm", "prm")
            val decoded = StringBuilder()
            dumpProfile(
                decoded,
                profile.addMetadata(metadata, MetadataVersion.V_002),
                Apk(apk),
                ObfuscationMap.Empty,
                strict = true,
            )
            check(hasStartupRule(decoded.lineSequence())) { "No MainActivity startup rule in $apk baseline.prof" }
        }
    }
}

androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    variant.packaging.resources.excludes.add("META-INF/*.version")
}

androidComponents.onVariants { variant ->
    if (variant.name !in setOf("debug", "release")) return@onVariants
    val variantTaskName = variant.name.replaceFirstChar { it.uppercaseChar() }
    val outputName = variant.outputs.single().outputFileName
    val apkFile = variant.artifacts.get(SingleArtifact.APK).map { it.file(outputName.get()) }
    val exportApk = tasks.register<Copy>("export${variantTaskName}Apk") {
        group = "build"
        description = "Export the ${variant.name} manager APK to out/manager.apk."
        from(apkFile) { rename { "manager.apk" } }
        into(rootProject.layout.projectDirectory.dir("../out"))
    }
    tasks.matching { it.name == "assemble$variantTaskName" }.configureEach { dependsOn(exportApk) }

    if (variant.name != "release") return@onVariants
    val verifyProfile = tasks.register<VerifyReleaseBaselineProfile>("verifyReleaseBaselineProfile") {
        group = "verification"
        apk.set(apkFile)
        rules.set(layout.projectDirectory.file("src/main/generated/baselineProfiles/baseline-prof.txt"))
    }
    tasks.matching { it.name == "check" }.configureEach { dependsOn(verifyProfile) }
}
