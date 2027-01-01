package org.lsposed.manager.data.framework

import android.content.Context
import android.content.pm.ApplicationInfo
import java.util.Properties
import java.util.zip.ZipFile
import org.lsposed.manager.data.io.BoundedStreams

internal data class ModuleMetadata(
    val description: String,
    val minimumApi: Int,
    val targetApi: Int,
    val staticScope: Boolean,
    val recommendedScope: Set<String>,
) {
    companion object {
        /** Only reads declared metadata; never loads or executes any module code. */
        fun read(context: Context, info: ApplicationInfo, legacy: Boolean): ModuleMetadata {
            val manager = context.packageManager
            val metadata = info.metaData
            if (legacy) {
                val minimum = metadata?.get("xposedminversion")?.toString()?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
                val descriptionValue = metadata?.get("xposeddescription")
                val description = when (descriptionValue) {
                    is String -> descriptionValue
                    is Int -> runCatching { manager.getResourcesForApplication(info).getString(descriptionValue) }.getOrDefault("")
                    else -> ""
                }
                val scopeValue = metadata?.get("xposedscope")
                val scope = when (scopeValue) {
                    is String -> scopeValue.split(';')
                    is Int -> runCatching { manager.getResourcesForApplication(info).getStringArray(scopeValue).toList() }.getOrDefault(emptyList())
                    else -> emptyList()
                }.map {
                    // Historical Xposed metadata reverses "system" and "android".
                    when (it) {
                        "system" -> "android"
                        "android" -> "system"
                        else -> it
                    }
                }.filter(String::isNotBlank).toSet()
                return ModuleMetadata(description, minimum, minimum, false, scope)
            }
            val description = runCatching { info.loadDescription(manager)?.toString().orEmpty() }.getOrDefault("")
            val paths = info.splitSourceDirs.orEmpty().toList() + listOfNotNull(info.sourceDir)
            for (path in paths) {
                val result = runCatching {
                    ZipFile(path).use { apk ->
                        if (apk.getEntry("META-INF/xposed/java_init.list") == null) return@use null
                        val properties = Properties()
                        apk.getEntry("META-INF/xposed/module.prop")?.let { entry ->
                            apk.getInputStream(entry).use { input ->
                                BoundedStreams.bytes(input, 64 * 1024).inputStream().use(properties::load)
                            }
                        }
                        val scope = apk.getEntry("META-INF/xposed/scope.list")?.let { entry ->
                            apk.getInputStream(entry).use { input ->
                                BoundedStreams.bytes(input, 64 * 1024).toString(Charsets.UTF_8)
                                    .lineSequence().map(String::trim).filter { it.isNotEmpty() && !it.startsWith('#') }.toSet()
                            }
                        }.orEmpty()
                        ModuleMetadata(
                            description,
                            properties.getProperty("minApiVersion")?.toIntOrNull() ?: 100,
                            properties.getProperty("targetApiVersion")?.toIntOrNull() ?: 100,
                            properties.getProperty("staticScope") == "true",
                            scope,
                        )
                    }
                }.getOrNull()
                if (result != null) return result
            }
            return ModuleMetadata(description, 100, 100, false, emptySet())
        }
    }
}
