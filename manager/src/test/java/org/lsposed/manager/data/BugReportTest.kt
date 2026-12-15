package org.lsposed.manager.data

import android.content.Intent
import android.os.IBinder
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.lsposed.manager.R
import org.lsposed.manager.protocol.Fake7954Service
import org.lsposed.manager.protocol.ManagerConnection
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BugReportTest {
    @Test
    fun reportReadsLatestCurrentTypeLogAndIncludesDescriptionInSendIntent() {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            val file = File(activity.cacheDir, "report-test.log").apply { writeText("Preview log") }
            val service = Fake7954Service { code, _, reply, _ ->
                reply!!.writeNoException()
                when (code) {
                    3, 4, 28, 54 -> reply.writeInt(0) // Empty package, enabled-module, user and module lists.
                    60 -> reply.writeStringList(emptyList())
                    17, 18 -> ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
                        reply.writeInt(1)
                        it.writeToParcel(reply, 0)
                    }
                    else -> error("Unexpected report transaction: $code")
                }
                true
            }
            lateinit var death: IBinder.DeathRecipient
            val binder = object : IBinder by service {
                override fun linkToDeath(recipient: IBinder.DeathRecipient, flags: Int) { death = recipient }
                override fun unlinkToDeath(recipient: IBinder.DeathRecipient, flags: Int) = true
            }
            assertTrue(ManagerConnection.attach(binder))
            val model = ViewModelProvider(activity)[ManagerViewModel::class.java]
            try {
                runBlocking {
                    withTimeout(5_000) {
                        model.state.first { it.frameworkAvailable && !it.loading }
                        model.refreshLogs(true)
                        model.state.first { it.logLoaded && !it.logLoading }
                        file.writeText("OLD".repeat(100_000) + "\nFresh log at submission\n")
                        model.sendBugReport("Problem\nReproduction steps")
                        val effect = model.effects.first() as ManagerEffect.Launch
                        assertEquals(Intent.ACTION_CHOOSER, effect.intent.action)
                        val report = effect.intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
                        assertEquals(Intent.ACTION_SEND, report.action)
                        assertEquals("text/plain", report.type)
                        assertEquals(activity.getString(R.string.ui_report_subject), report.getStringExtra(Intent.EXTRA_SUBJECT))
                        val body = report.getStringExtra(Intent.EXTRA_TEXT)!!
                        assertTrue(body.startsWith("Problem\nReproduction steps"))
                        assertTrue(body.contains(activity.getString(R.string.ui_verbose_log)))
                        assertTrue(body.endsWith("Fresh log at submission\n"))
                        assertFalse(body.contains("Preview log"))
                        assertTrue(body.length < file.length())
                        assertFalse(service.calls.contains(18))
                    }
                }
            } finally {
                death.binderDied()
                activity.viewModelStore.clear()
                file.delete()
            }
        }
    }
}
