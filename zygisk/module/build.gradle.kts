import cc.star0.zygisk.wearlspm.build.AarClassesJar
import cc.star0.zygisk.wearlspm.build.Dex
import cc.star0.zygisk.wearlspm.build.EngineManifest
import com.android.build.api.artifact.SingleArtifact
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.bundling.Jar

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
val repository = layout.projectDirectory.dir("../..")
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

// --- module output ---
val executables = setOf("post-fs-data.sh", "app_process", "prepare.sh", "action.sh",
    "customize.sh", "META-INF/com/google/android/update-binary")
val moduleFiles = executables + setOf("common.sh", "module.prop", "skip_mount",
    "META-INF/com/google/android/updater-script")
tasks.register<Sync>("exportModule") {
    group = "build"
    description = "Export compiled module contents to out/module for final packaging."
    from(magisk) { include(moduleFiles) }
    from(repository.file("LICENSE"))
    from(engineJar) { rename { "patcher.jar" } }
    from(bootstrapDex.flatMap { it.outputDirectory }) {
        include("classes*.dex")
        rename { name -> name.replaceFirst("classes", "bootstrap") }
    }
    from(engineManifest.flatMap { it.manifest })
    filePermissions { unix("0644") }
    filesMatching(executables) { permissions { unix("0755") } }
    into(repository.dir("out/module"))
}
