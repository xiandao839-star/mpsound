package com.mpsound.pro.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import com.mpsound.pro.data.PresetRepository
import com.mpsound.pro.model.AudioSessionStatus
import com.mpsound.pro.model.EqBandDefinitions
import com.mpsound.pro.model.EqPreset
import com.mpsound.pro.model.EqualizerSettings
import com.mpsound.pro.model.MbcMode
import com.mpsound.pro.model.ReverbPreset
import com.mpsound.pro.service.AudioFxForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

object AudioEngineController {

    private lateinit var appContext: Context
    private lateinit var repository: PresetRepository
    private val engine = AudioFxEngine()
    private var initialized = false

    private val _settings = MutableStateFlow(EqualizerSettings())
    val settings: StateFlow<EqualizerSettings> = _settings.asStateFlow()

    private val _sessionStatus = MutableStateFlow(AudioSessionStatus())
    val sessionStatus: StateFlow<AudioSessionStatus> = _sessionStatus.asStateFlow()

    private val _presets = MutableStateFlow<List<EqPreset>>(emptyList())
    val presets: StateFlow<List<EqPreset>> = _presets.asStateFlow()

    private val _deviceProfiles = MutableStateFlow<Map<String, String>>(emptyMap())
    val deviceProfiles: StateFlow<Map<String, String>> = _deviceProfiles.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        repository = PresetRepository(appContext)
        val builtIn = repository.loadBuiltInPresets()
        val custom = repository.loadCustomPresets()
        _presets.value = builtIn + custom
        _settings.value = repository.loadSettings()
        _deviceProfiles.value = repository.loadDeviceProfiles()
        initialized = true
    }

    fun updateSettings(transform: (EqualizerSettings) -> EqualizerSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        repository.saveSettings(updated)
        applyCurrentEngineState(startServiceIfActive = true)
    }

    fun setBandGain(index: Int, gainDb: Float) {
        val clamped = gainDb.coerceIn(-15f, 15f)
        updateSettings { cur ->
            if (cur.isTenBand) {
                val next10 = cur.gains10Db.toMutableList().apply { if (index in indices) this[index] = clamped }
                cur.copy(
                    selectedPresetId = "custom",
                    gains10Db = next10,
                    gains5Db = EqBandDefinitions.convert10To5(next10)
                )
            } else {
                val next5 = cur.gains5Db.toMutableList().apply { if (index in indices) this[index] = clamped }
                cur.copy(
                    selectedPresetId = "custom",
                    gains5Db = next5,
                    gains10Db = EqBandDefinitions.convert5To10(next5)
                )
            }
        }
    }

    fun applyPreset(presetId: String) {
        val preset = _presets.value.firstOrNull { it.id == presetId } ?: return
        updateSettings { cur ->
            cur.copy(
                selectedPresetId = preset.id,
                gains10Db = preset.gains10Db,
                gains5Db = preset.gains5Db,
                bassBoostEnabled = preset.bassBoostEnabled ?: cur.bassBoostEnabled,
                bassBoostFreqHz = preset.bassBoostFreqHz ?: cur.bassBoostFreqHz,
                bassBoostGainDb = preset.bassBoostGainDb ?: cur.bassBoostGainDb,
                mbcMode = preset.mbcMode ?: cur.mbcMode,
                loudnessEnabled = preset.loudnessEnabled ?: cur.loudnessEnabled,
                loudnessGainDb = preset.loudnessGainDb ?: cur.loudnessGainDb,
                balanceEnabled = preset.balanceEnabled ?: cur.balanceEnabled,
                channelBalance = preset.channelBalance ?: cur.channelBalance,
                virtualizerEnabled = preset.virtualizerEnabled ?: cur.virtualizerEnabled,
                virtualizerStrength = preset.virtualizerStrength ?: cur.virtualizerStrength,
                reverbEnabled = preset.reverbEnabled ?: cur.reverbEnabled,
                reverbPreset = preset.reverbPreset ?: cur.reverbPreset
            )
        }
    }

    fun saveCustomPreset(name: String): EqPreset {
        val trimmed = name.trim().ifEmpty { "Custom Profile" }
        val s = _settings.value
        val newPreset = EqPreset(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            category = "custom",
            gains10Db = s.gains10Db,
            gains5Db = s.gains5Db,
            isCustom = true,
            bassBoostEnabled = s.bassBoostEnabled,
            bassBoostFreqHz = s.bassBoostFreqHz,
            bassBoostGainDb = s.bassBoostGainDb,
            mbcMode = s.mbcMode,
            loudnessEnabled = s.loudnessEnabled,
            loudnessGainDb = s.loudnessGainDb,
            balanceEnabled = s.balanceEnabled,
            channelBalance = s.channelBalance,
            virtualizerEnabled = s.virtualizerEnabled,
            virtualizerStrength = s.virtualizerStrength,
            reverbEnabled = s.reverbEnabled,
            reverbPreset = s.reverbPreset
        )
        val nextList = _presets.value + newPreset
        _presets.value = nextList
        repository.saveCustomPresets(nextList)
        updateSettings { it.copy(selectedPresetId = newPreset.id) }
        return newPreset
    }

    fun deleteCustomPreset(presetId: String) {
        val nextList = _presets.value.filterNot { it.isCustom && it.id == presetId }
        _presets.value = nextList
        repository.saveCustomPresets(nextList)

        val cleanedMap = _deviceProfiles.value.filterValues { it != presetId }
        if (cleanedMap.size != _deviceProfiles.value.size) {
            _deviceProfiles.value = cleanedMap
            repository.saveDeviceProfiles(cleanedMap)
        }
        if (_settings.value.selectedPresetId == presetId) {
            updateSettings { it.copy(selectedPresetId = "custom") }
        }
    }

    fun bindPresetToCurrentDevice(presetId: String?) {
        val deviceKey = _sessionStatus.value.activeDeviceKey
        val nextMap = _deviceProfiles.value.toMutableMap()
        if (presetId == null) {
            nextMap.remove(deviceKey)
        } else {
            nextMap[deviceKey] = presetId
        }
        _deviceProfiles.value = nextMap
        repository.saveDeviceProfiles(nextMap)
    }

    fun removeDeviceBinding(deviceKey: String) {
        val nextMap = _deviceProfiles.value.toMutableMap().apply { remove(deviceKey) }
        _deviceProfiles.value = nextMap
        repository.saveDeviceProfiles(nextMap)
    }

    fun onAudioSessionOpened(sessionId: Int, packageName: String?) {
        if (sessionId <= 0) return
        val label = packageName?.takeIf { it.isNotBlank() } ?: "Media App"
        _sessionStatus.update { it.copy(sessionId = sessionId, packageName = label) }
        if (_settings.value.hasAnyActiveEffect()) {
            applyCurrentEngineState(startServiceIfActive = true)
        }
    }

    fun onAudioSessionClosed(sessionId: Int) {
        if (_sessionStatus.value.sessionId == sessionId || sessionId == 0) {
            _sessionStatus.update { it.copy(sessionId = 0, packageName = "Global Mix") }
            if (_settings.value.hasAnyActiveEffect()) {
                applyCurrentEngineState(startServiceIfActive = true)
            }
        }
    }

    fun onOutputDeviceChanged(deviceKey: String, deviceLabel: String) {
        val changed = _sessionStatus.value.activeDeviceKey != deviceKey
        _sessionStatus.update {
            it.copy(activeDeviceKey = deviceKey, activeDeviceLabel = deviceLabel)
        }
        if (changed) {
            val linkedPresetId = _deviceProfiles.value[deviceKey]
            if (linkedPresetId != null && _presets.value.any { it.id == linkedPresetId }) {
                applyPreset(linkedPresetId)
            }
        }
    }

    fun disableAllEffects() {
        updateSettings {
            it.copy(
                eqEnabled = false,
                bassBoostEnabled = false,
                mbcMode = MbcMode.OFF,
                loudnessEnabled = false,
                balanceEnabled = false,
                virtualizerEnabled = false,
                reverbEnabled = false,
                reverbPreset = ReverbPreset.NONE
            )
        }
    }

    fun applyCurrentEngineState(startServiceIfActive: Boolean = false) {
        if (!initialized) return
        val curSettings = _settings.value
        val curSession = _sessionStatus.value.sessionId
        val result = engine.apply(curSession, curSettings)
        _sessionStatus.update {
            it.copy(
                isEngineActive = result.active,
                usingDynamicsProcessing = result.usingDynamicsProcessing,
                lastError = result.error
            )
        }
        if (startServiceIfActive) {
            val intent = Intent(appContext, AudioFxForegroundService::class.java).apply {
                action = if (curSettings.hasAnyActiveEffect()) {
                    AudioFxForegroundService.ACTION_START_OR_UPDATE
                } else {
                    AudioFxForegroundService.ACTION_STOP
                }
            }
            if (curSettings.hasAnyActiveEffect()) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        appContext.startForegroundService(intent)
                    } else {
                        appContext.startService(intent)
                    }
                }
            } else {
                appContext.stopService(intent)
            }
        }
    }

    fun releaseEngine() {
        engine.release()
        _sessionStatus.update { it.copy(isEngineActive = false) }
    }

    fun exportBackup(output: OutputStream) {
        repository.exportBackup(output, _settings.value, _presets.value, _deviceProfiles.value)
    }

    fun importBackup(input: InputStream): Int {
        val restored = repository.importBackup(input, _settings.value)
        val builtIn = _presets.value.filterNot { it.isCustom }
        val existingCustom = _presets.value.filter { it.isCustom }.associateBy { it.id }.toMutableMap()
        restored.customPresets.forEach { existingCustom[it.id] = it }
        val mergedPresets = builtIn + existingCustom.values
        _presets.value = mergedPresets
        repository.saveCustomPresets(mergedPresets)

        val mergedDevices = _deviceProfiles.value + restored.deviceProfiles
        _deviceProfiles.value = mergedDevices
        repository.saveDeviceProfiles(mergedDevices)

        restored.importedSettings?.let { restoredSettings ->
            _settings.value = restoredSettings
            repository.saveSettings(restoredSettings)
            applyCurrentEngineState(startServiceIfActive = true)
        }
        return restored.customPresets.size
    }
}
