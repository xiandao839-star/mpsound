package com.mpsound.pro

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.mpsound.pro.audio.AudioEngineController
import com.mpsound.pro.ui.MainScreen
import com.mpsound.pro.ui.i18n.AppI18n
import com.mpsound.pro.ui.theme.MPSoundProTheme

class MainActivity : ComponentActivity() {

    private var statusMessage by mutableStateOf<String?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions are optional enhancements; app continues gracefully */ }

    private val createBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val strings = AppI18n.of(AudioEngineController.settings.value.language)
            runCatching {
                contentResolver.openOutputStream(uri)?.use { out ->
                    AudioEngineController.exportBackup(out)
                }
                statusMessage = strings.backupSaved
            }.onFailure { err ->
                statusMessage = strings.backupFailed(err.message ?: "unknown")
            }
        }
    }

    private val restoreBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val strings = AppI18n.of(AudioEngineController.settings.value.language)
            runCatching {
                val count = contentResolver.openInputStream(uri)?.use { input ->
                    AudioEngineController.importBackup(input)
                } ?: 0
                statusMessage = strings.restoreSuccess(count)
            }.onFailure { err ->
                statusMessage = strings.restoreFailed(err.message ?: "unknown")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AudioEngineController.init(this)
        requestOptionalRuntimePermissions()

        if (AudioEngineController.settings.value.hasAnyActiveEffect()) {
            AudioEngineController.applyCurrentEngineState(startServiceIfActive = true)
        }

        setContent {
            MPSoundProTheme {
                MainScreen(
                    onRequestBackup = { createBackupLauncher.launch("mpsound_pro_backup.json") },
                    onRequestRestore = { restoreBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                    statusBannerMessage = statusMessage
                )
            }
        }
    }

    private fun requestOptionalRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }
}
