package org.lsposed.manager.protocol

import android.os.Binder
import android.os.IBinder
import android.os.Parcel

/** Never make synchronous framework calls from inside an incoming Binder callback. */
internal class ChangeDispatcher(private val changed: () -> Unit) : Binder() {
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == IBinder.INTERFACE_TRANSACTION) {
            reply?.writeString(DESCRIPTOR)
            return true
        }
        if (code !in 2..5) return super.onTransact(code, data, reply, flags)
        data.enforceInterface(DESCRIPTOR)
        // All four payloads invalidate snapshots. Their parcel contents need not be materialized.
        changed()
        return true // one-way: no reply and no exception header
    }

    companion object {
        const val DESCRIPTOR = "org.lsposed.lspd.ILSPManagerDispatchService"
    }
}
