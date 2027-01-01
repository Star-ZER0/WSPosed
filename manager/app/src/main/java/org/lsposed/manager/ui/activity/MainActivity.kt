package org.lsposed.manager.ui.activity

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import org.lsposed.manager.R
import org.lsposed.manager.data.model.ManagerEffect
import org.lsposed.manager.ui.WearManagerApp
import org.lsposed.manager.ui.WearRuntime
import org.lsposed.manager.ui.component.WearToastState
import org.lsposed.manager.ui.viewmodel.ManagerViewModel

class MainActivity : ComponentActivity() {
    private val manager: ManagerViewModel by viewModels()
    private var managerReady = false
    private val unlockGate by lazy { UserUnlockGate(this, ::showManager) }
    private val toast = WearToastState()
    private val exportDocument = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (!managerReady) return@registerForActivityResult
        val uri = result.data?.data?.takeIf { result.resultCode == RESULT_OK }
        if (uri != null) manager.saveExport(uri) else manager.cancelExport()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(true)
        setContentView(
            TextView(this).apply {
                setText(R.string.ui_unlock_required)
                gravity = Gravity.CENTER
                setPadding(48, 32, 48, 32)
                setTextColor(android.graphics.Color.WHITE)
                setBackgroundColor(android.graphics.Color.BLACK)
            },
        )
        unlockGate.start()
    }

    private fun showManager() {
        if (managerReady) return
        managerReady = true
        setContent {
            val state by manager.state.collectAsStateWithLifecycle()
            val supportsAmbient = remember { WearRuntime.hasAmbientApi(classLoader) }
            LaunchedEffect(manager) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    manager.effects.collect { effect ->
                        val intent = when (effect) {
                            is ManagerEffect.Feedback -> {
                                toast.show(effect.message)
                                null
                            }

                            is ManagerEffect.Launch -> effect.intent

                            is ManagerEffect.ExportDocument -> {
                                try {
                                    exportDocument.launch(
                                        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                            addCategory(Intent.CATEGORY_OPENABLE)
                                            type = effect.mimeType
                                            putExtra(Intent.EXTRA_TITLE, effect.suggestedName)
                                        },
                                    )
                                } catch (_: ActivityNotFoundException) {
                                    toast.show(getString(R.string.ui_file_picker_unavailable))
                                } catch (_: SecurityException) {
                                    toast.show(getString(R.string.ui_file_picker_unavailable))
                                }
                                null
                            }
                        }
                        try {
                            if (intent != null) startActivity(intent)
                        } catch (_: ActivityNotFoundException) {
                            showLaunchError()
                        } catch (_: SecurityException) {
                            showLaunchError()
                        }
                    }
                }
            }
            CompositionLocalProvider(
                LocalAmbientModeManager provides if (supportsAmbient) rememberAmbientModeManager() else null,
            ) {
                WearManagerApp(state, manager, toast)
            }
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) manager.onForegroundChanged(true)
    }

    override fun onResume() {
        super.onResume()
        if (managerReady) manager.onForegroundChanged(true) else unlockGate.start()
    }

    override fun onPause() {
        if (managerReady) manager.onForegroundChanged(false)
        super.onPause()
    }

    override fun onDestroy() {
        unlockGate.stop()
        super.onDestroy()
    }

    private fun showLaunchError() = toast.show(getString(R.string.ui_launch_unavailable))
}
