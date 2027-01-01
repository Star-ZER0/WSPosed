package org.lsposed.manager.data.io

import android.content.Context
import android.content.res.Configuration
import android.os.RemoteException
import androidx.annotation.StringRes
import java.util.Locale
import org.lsposed.manager.R
import org.lsposed.manager.data.repository.SizeLimitException

internal fun Context.managerString(@StringRes id: Int, vararg args: Any): String {
    val language = getSharedPreferences("wear_ui_appearance", Context.MODE_PRIVATE).getString("language", "")
    val localized = if (language.isNullOrEmpty()) {
        this
    } else {
        createConfigurationContext(
            Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
        )
    }
    return if (args.isEmpty()) localized.getString(id) else localized.getString(id, *args)
}

// Resolve protocol errors only when feedback reaches the manager, without retaining a Context.
internal class InputError(@StringRes val id: Int, vararg val args: Any) : IllegalArgumentException()
internal class FrameworkError(@StringRes val id: Int, vararg val args: Any) : IllegalStateException()
internal class FrameworkRemoteError(@StringRes val id: Int, vararg val args: Any) : RemoteException()

internal fun Throwable.managerMessage(context: Context): String? = when (this) {
    is SizeLimitException -> context.managerString(R.string.ui_size_limit, limit / 1024 / 1024)
    is InputError -> context.managerString(id, *args)
    is FrameworkError -> context.managerString(id, *args)
    is FrameworkRemoteError -> context.managerString(id, *args)
    else -> message
}
