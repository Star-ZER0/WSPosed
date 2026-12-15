package cc.star0.zygisk.wearlspm.bootstrap;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Supplies original daemon paths to the patched LSPosed entry points. */
public final class Main {
    private Main() {}

    public static Path managerPath() {
        return Paths.get("/data/adb/modules/zygisk_wearlspm/manager.apk");
    }

    public static String daemonApk() {
        String daemon = System.getProperty("wearlspm.daemon");
        if (daemon == null || daemon.isEmpty()) {
            throw new IllegalStateException("WearLSPM: daemon APK path is missing");
        }
        return daemon;
    }

    public static void main(String[] args) throws Throwable {
        String daemon = daemonApk();
        if (!new File(daemon).isFile()) {
            throw new IllegalStateException("WearLSPM: daemon APK is missing");
        }

        System.err.println("WearLSPM: manager override active");
        Class<?> main = Class.forName("org.lsposed.lspd.Main", true, Main.class.getClassLoader());
        try {
            main.getMethod("main", String[].class).invoke(null, (Object) args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}

