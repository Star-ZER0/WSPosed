package org.lsposed.manager;

import android.os.IBinder;
import org.lsposed.manager.protocol.ManagerConnection;

/** These exact entry points are called or replaced by LSPosed's parasitic loader. */
public final class Constants {
    private Constants() {}

    public static boolean setBinder(IBinder binder) {
        return ManagerConnection.INSTANCE.attach(binder);
    }

    /** Callback endpoint requested by the framework's manager loader. */
    public static IBinder getClientService() {
        return ManagerConnection.INSTANCE.getDispatchBinder();
    }
}
