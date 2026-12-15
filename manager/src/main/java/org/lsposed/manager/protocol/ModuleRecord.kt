package org.lsposed.manager.protocol

import android.content.pm.PackageInfo
import android.os.BadParcelableException
import android.os.Parcel
import androidx.core.util.size

internal data class ModuleRecord(
    val packageName: String,
    val apkPath: String,
    val uid: Int,
    val minimumApi: Int,
    val targetApi: Int,
    val staticScope: Boolean,
    val autoHotReload: Boolean,
    val installedUsers: Set<Int>,
    val readableLegacyPreferences: Boolean,
    val packageInfo: PackageInfo?,
    val recommendedScope: Set<String>,
) {
    val legacy: Boolean get() = targetApi < 100

    companion object {
        const val PARCEL_CLASS = "org.lsposed.lspd.models.ModuleInfo"

        /** Exact 7954 ModuleInfo writer order; there is no stable-AIDL size header here. */
        fun read(parcel: Parcel): ModuleRecord = with(parcel) {
            val packageName = readString() ?: throw BadParcelableException("Module package is null")
            val path = readString() ?: throw BadParcelableException("Module path is null")
            val uid = readInt()
            val minimumApi = readInt()
            val targetApi = readInt()
            val staticScope = readByte().toInt() != 0
            val autoHotReload = readByte().toInt() != 0
            val users = readSparseBooleanArray() ?: throw BadParcelableException("Module users are null")
            val readablePreferences = readByte().toInt() != 0
            val info = readPackageInfoParcelable()
            val recommendedScope = createStringArrayList().orEmpty().toSet()
            ModuleRecord(
                packageName, path, uid, minimumApi, targetApi, staticScope, autoHotReload,
                buildSet { for (index in 0 until users.size) if (users.valueAt(index)) add(users.keyAt(index)) },
                readablePreferences, info, recommendedScope,
            )
        }
    }
}

internal fun Parcel.readPackageInfoParcelable(): PackageInfo? {
    val name = readString() ?: return null
    if (name != "android.content.pm.PackageInfo") throw BadParcelableException("Unexpected package parcelable: $name")
    return PackageInfo.CREATOR.createFromParcel(this)
}
