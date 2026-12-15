import cc.star0.zygisk.wearlspm.build.Dex

plugins {
    `java-library`
}

// DexPatch also runs on Android's ART through D8, so it stays within the Java 8 API.
java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

dependencies {
    // Not transitive: dexlib2 would otherwise add jsr305, which only carries annotations.
    implementation(zygiskLibs.dexlib2) { isTransitive = false }
    implementation(zygiskLibs.guava) { isTransitive = false }
    implementation(zygiskLibs.failureaccess) { isTransitive = false }
}

val dex = tasks.register<Dex>("patcherDex") {
    group = "build"
    description = "Compile the patcher and its dependencies to DEX for the device."
    // D8 reads the dependency jars directly; only the patcher's own classes are directories.
    classes.from(configurations.runtimeClasspath, sourceSets.main.get().output.classesDirs)
    outputDirectory.set(layout.buildDirectory.dir("patcher-dex"))
}

tasks.jar {
    description = "Assemble patcher.jar: the device DEX and dependency licenses."
    archiveFileName.set("patcher.jar")
    // The JVM classes are host-side build inputs; ART loads classes.dex from the jar.
    exclude("**/*.class")
    // src/main/resources (META-INF/licenses) is already part of the jar.
    from(dex)
}
