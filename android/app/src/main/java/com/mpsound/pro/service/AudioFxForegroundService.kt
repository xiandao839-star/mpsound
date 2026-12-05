package com.mpsound.pro.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mpsound.pro.MainActivity
import com.mpsound.pro.R
import com.mpsound.pro.audio.AudioEngineController

class AudioFxForegroundService : Service() {

    private var audioManager: AudioManager? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            detectAndNotifyActiveOutputDevice()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            detectAndNotifyActiveOutputDevice()
        }
    }

    override fun onCreate() {
        super.onCreate()
        AudioEngineController.init(this)
        createNotificationChannel()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManager?.registerAudioDeviceCallback(deviceCallback, mainHandler)
        detectAndNotifyActiveOutputDevice()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                if (intent.getBooleanExtra(EXTRA_DISABLE_ALL, false)) {
                    AudioEngineController.disableAllEffects()
                }
                AudioEngineController.releaseEngine()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                detectAndNotifyActiveOutputDevice()
                AudioEngineController.applyCurrentEngineState(startServiceIfActive = false)
                val notification = buildNotification()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        audioManager?.unregisterAudioDeviceCallback(deviceCallback)
        AudioEngineController.releaseEngine()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun detectAndNotifyActiveOutputDevice() {
        val manager = audioManager ?: return
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val btDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                it.type == AudioDeviceInfo.TYPE_HEARING_AID
        }
        if (btDevice != null) {
            val canReadBtName = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
            val rawName = if (canReadBtName) {
                btDevice.productName?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val label = rawName ?: "Bluetooth Audio"
            val key = "BT:${label.uppercase()}"
            AudioEngineController.onOutputDeviceChanged(key, label)
            return
        }

        val wiredDevice = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_LINE_ANALOG
        }
        if (wiredDevice != null) {
            val label = if (wiredDevice.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                wiredDevice.type == AudioDeviceInfo.TYPE_USB_DEVICE
            ) {
                "USB Audio"
            } else {
                "Wired Headphones"
            }
            AudioEngineController.onOutputDeviceChanged("WIRED", label)
            return
        }

        AudioEngineController.onOutputDeviceChanged("SPEAKER", "Device Speaker")
    }

    private fun buildNotification(): Notification {
        val status = AudioEngineController.sessionStatus.value
        val settings = AudioEngineController.settings.value
        val activePresetName = AudioEngineController.presets.value
            .firstOrNull { it.id == settings.selectedPresetId }?.name ?: "Custom"

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AudioFxForegroundService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_DISABLE_ALL, true)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val modeLabel = if (settings.forceGlobalMix || status.sessionId == 0) {
            "Global Mix"
        } else {
            status.packageName
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_eq_notification)
            .setContentTitle("MPSound Pro • $activePresetName")
            .setContentText("${status.activeDeviceLabel} • $modeLabel")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MPSound Audio Engine",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps MPSound Pro audio effects active in the background"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "mpsound_audio_engine"
        const val NOTIFICATION_ID = 4101
        const val ACTION_START_OR_UPDATE = "com.mpsound.pro.action.START_OR_UPDATE"
        const val ACTION_STOP = "com.mpsound.pro.action.STOP"
        const val EXTRA_DISABLE_ALL = "disable_all"
    }
}
