import cc.star0.zygisk.wearlspm.build.AarClassesJar
import cc.star0.zygisk.wearlspm.build.ApkVersionSource
import cc.star0.zygisk.wearlspm.build.Dex
import cc.star0.zygisk.wearlspm.build.EngineManifest
import com.android.SdkConstants
import com.android.build.api.artifact.SingleArtifact
import org.gradle.api.GradleException
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.Zip

plugins {
    alias(zygiskLibs.plugins.android.library)
}

android {
    namespace = "cc.star0.zygisk.wearlspm"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        minSdk = 28
    }
}

val magisk = layout.projectDirectory.dir("src/main/magisk")
val dist = rootProject.layout.projectDirectory.dir("dist")
val patcher = project(":patcher")

// Use AGP's compile platform and the same Build Tools for D8 and AAPT2.
val sdkDir = androidComponents.sdkComponents.sdkDirectory
val sdkBuildTools = android.buildToolsVersion
val platformJar = androidComponents.sdkComponents.bootClasspath.map { classpath ->
    classpath.single { it.asFile.name == "android.jar" }
}

fun Dex.useSdk() {
    d8Jar.set(sdkDir.map { it.file("build-tools/$sdkBuildTools/lib/d8.jar") })
    androidJar.set(platformJar)
}

patcher.tasks.withType<Dex>().configureEach { useSdk() }

// --- engine ---
// The release AAR's classes.jar is the engine's bootstrap classes.
val releaseAarFile = objects.fileProperty()
androidComponents.onVariants(androidComponents.selector().withName("release")) { variant ->
    releaseAarFile.set(variant.artifacts.get(SingleArtifact.AAR))
}
val bootstrapClasses = tasks.register<AarClassesJar>("bootstrapClasses") {
    description = "Pull classes.jar, the bootstrap classes, out of the release AAR."
    aar.set(releaseAarFile)
    jar.set(layout.buildDirectory.file("bootstrap/classes.jar"))
}
val bootstrapDex = tasks.register<Dex>("bootstrapDex") {
    group = "build"
    description = "Compile the bootstrap to DEX."
    useSdk()
    classes.from(bootstrapClasses.flatMap { it.jar })
    outputDirectory.set(layout.buildDirectory.dir("bootstrap-dex"))
}
val bootstrapDexFile = bootstrapDex.flatMap { it.outputDirectory.file("classes.dex") }
// The engine is built by :patcher; configure it first so its jar task can be named.
evaluationDependsOn(patcher.path)
val engineJar = patcher.tasks.named<Jar>("jar").flatMap { it.archiveFile }
val engineManifest = tasks.register<EngineManifest>("engineManifest") {
    group = "build"
    description = "Write engine.sha256 for installation and startup checks."
    this.patcherJar.set(engineJar)
    bootstrapDex.set(bootstrapDexFile)
    manifest.set(layout.buildDirectory.file("engine/engine.sha256"))
}

// --- packaging ---
val executables = setOf("post-fs-data.sh", "app_process", "prepare.sh", "action.sh",
    "customize.sh", "META-INF/com/google/android/update-binary")
val moduleFiles = executables + setOf("common.sh", "module.prop", "skip_mount",
    "META-INF/com/google/android/updater-script")
val managerApk = providers.gradleProperty("managerApk").map(rootProject.layout.projectDirectory::file)
val managerVersion = providers.of(ApkVersionSource::class) {
    parameters.apk.set(managerApk)
    parameters.aapt2.set(sdkDir.map { sdk ->
        sdk.file("build-tools/$sdkBuildTools/${SdkConstants.FN_AAPT2}")
    })
}

fun Sync.stage(template: Boolean) {
    group = "build"
    description = if (template) "Stage a non-installable template without a manager APK."
        else "Stage the module directory with the manager APK."
    from(magisk) { include(moduleFiles) }
    from(rootDir.resolve("LICENSE"))
    from(engineJar) { rename { "patcher.jar" } }
    from(bootstrapDex.flatMap { it.outputDirectory }) {
        include("classes*.dex")
        rename { name -> name.replaceFirst("classes", "bootstrap") }
    }
    from(engineManifest.flatMap { it.manifest })
    if (!template) {
        val version = managerVersion
        inputs.property("managerVersion", version)
        filesMatching("module.prop") {
            val apk = version.get()
            filter { line: String ->
                when {
                    line.startsWith("version=") -> "version=${apk.name()}"
                    line.startsWith("versionCode=") -> "versionCode=${apk.code()}"
                    else -> line
                }
            }
        }
        inputs.file(managerApk).withPropertyName("managerApk")
        from(managerApk) { rename { "manager.apk" } }
    }
    into(layout.buildDirectory.dir(if (template) "staged/template" else "staged/module"))
}

val stageModule = tasks.register<Sync>("stageModule") {
    val debugApk = rootProject.file("manager/build/outputs/apk/debug/manager-debug.apk")
    if (rootProject.findProject(":manager") != null && managerApk.orNull?.asFile == debugApk) {
        dependsOn(":manager:packageDebug")
    }
    stage(false)
}
val stageTemplate = tasks.register<Sync>("stageTemplate") { stage(true) }
val templateVersion = providers.fileContents(magisk.file("module.prop")).asText.map { text ->
    text.lineSequence().firstOrNull { it.startsWith("version=") }?.substringAfter('=')
        ?: throw GradleException("module.prop has no version=")
}

fun Zip.pack(stage: TaskProvider<Sync>, versionName: Provider<String>, suffix: String = "") {
    group = "build"
    from(stage)
    includeEmptyDirs = false
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    filePermissions { unix("0644") }
    filesMatching(executables) { permissions { unix("0755") } }
    destinationDirectory.set(dist)
    archiveFileName.set(versionName.map { version ->
        val fileVersion = version.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_")
        "WearLSPM-v$fileVersion$suffix.zip"
    })
}

tasks.register<Zip>("packageModule") {
    description = "Build the Magisk ZIP with the APK supplied via -PmanagerApk."
    pack(stageModule, managerVersion.map { it.name() })
}
tasks.register<Zip>("packageTemplate") {
    description = "Build a template ZIP without a manager APK."
    pack(stageTemplate, templateVersion, "-template")
}
