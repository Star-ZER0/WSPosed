# Add only exact rules for symbols reached through the LSPosed runtime protocol.
# Manifest entry points and library consumer rules are supplied automatically.

# Looked up by exact class/method name from the framework's class loader.
-keep class org.lsposed.manager.Constants {
    public static boolean setBinder(android.os.IBinder);
    public static android.os.IBinder getClientService();
}

# MainActivity's exact name and constructor are already kept by AAPT from the manifest.
