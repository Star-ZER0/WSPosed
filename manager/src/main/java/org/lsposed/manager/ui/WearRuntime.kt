package org.lsposed.manager.ui

internal object WearRuntime {
    // Some Android watches advertise wear-sdk but omit its newer ambient API.
    // Probe through the host class loader too: the manager can run parasitically.
    fun hasAmbientApi(classLoader: ClassLoader): Boolean = try {
        Class.forName("com.google.wear.Sdk", false, classLoader)
        Class.forName("com.google.wear.services.ambient.AmbientComponentState", false, classLoader)
        Class.forName("com.google.wear.services.ambient.AmbientManager", false, classLoader)
        Class.forName("com.google.wear.services.ambient.AmbientOptions", false, classLoader)
        true
    } catch (_: ClassNotFoundException) {
        false
    } catch (_: LinkageError) {
        false
    }
}
