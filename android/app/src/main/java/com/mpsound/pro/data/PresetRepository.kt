package com.mpsound.pro.data

import android.content.Context
import com.mpsound.pro.model.EqBandDefinitions
import com.mpsound.pro.model.EqPreset
import com.mpsound.pro.model.EqualizerSettings
import com.mpsound.pro.model.MbcMode
import com.mpsound.pro.model.ReverbPreset
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream

class PresetRepository(private val context: Context) {

    private val stateFile: File get() = File(context.filesDir, "mpsound_state.json")
    private val customPresetsFile: File get() = File(context.filesDir, "custom_presets.json")
    private val deviceMapFile: File get() = File(context.filesDir, "device_profiles.json")

    fun loadBuiltInPresets(): List<EqPreset> {
        val raw = context.assets.open("presets.json").bufferedReader().use { it.readText() }
        val root = JSONObject(raw)
        val arr = root.getJSONArray("presets")
        val list = ArrayList<EqPreset>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(
                EqPreset(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    category = obj.optString("category", "classic"),
                    gains10Db = obj.getJSONArray("gains10Db").toFloatList(10),
                    gains5Db = obj.getJSONArray("gains5Db").toFloatList(5),
                    isCustom = false
                )
            )
        }
        return list
    }

    fun loadCustomPresets(): List<EqPreset> {
        if (!customPresetsFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(customPresetsFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    add(parseCustomPreset(arr.getJSONObject(i)))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPresets(presets: List<EqPreset>) {
        val arr = JSONArray()
        presets.filter { it.isCustom }.forEach { preset ->
            arr.put(serializeCustomPreset(preset))
        }
        customPresetsFile.writeText(arr.toString(2))
    }

    fun loadSettings(): EqualizerSettings {
        if (!stateFile.exists()) return EqualizerSettings()
        return runCatching {
            val o = JSONObject(stateFile.readText())
            EqualizerSettings(
                eqEnabled = o.optBoolean("eqEnabled", true),
                isTenBand = o.optBoolean("isTenBand", true),
                legacyMode = o.optBoolean("legacyMode", false),
                selectedPresetId = o.optString("selectedPresetId", "flat"),
                gains10Db = o.optJSONArray("gains10Db")?.toFloatList(10) ?: List(10) { 0f },
                gains5Db = o.optJSONArray("gains5Db")?.toFloatList(5) ?: List(5) { 0f },
                bassBoostEnabled = o.optBoolean("bassBoostEnabled", false),
                bassBoostFreqHz = o.optInt("bassBoostFreqHz", 80).coerceIn(10, 150),
                bassBoostGainDb = o.optDouble("bassBoostGainDb", 4.5).toFloat().coerceIn(0f, 30f),
                bassBoostMaxGainDb = o.optDouble("bassBoostMaxGainDb", 15.0).toFloat().coerceIn(5f, 30f),
                mbcMode = MbcMode.fromId(o.optString("mbcMode", MbcMode.OFF.id)),
                loudnessEnabled = o.optBoolean("loudnessEnabled", false),
                loudnessGainDb = o.optDouble("loudnessGainDb", 0.0).toFloat().coerceIn(0f, 30f),
                loudnessMaxGainDb = o.optDouble("loudnessMaxGainDb", 20.0).toFloat().coerceIn(5f, 30f),
                balanceEnabled = o.optBoolean("balanceEnabled", false),
                channelBalance = o.optDouble("channelBalance", 0.0).toFloat().coerceIn(-1f, 1f),
                virtualizerEnabled = o.optBoolean("virtualizerEnabled", false),
                virtualizerStrength = o.optInt("virtualizerStrength", 0).coerceIn(0, 1000),
                reverbEnabled = o.optBoolean("reverbEnabled", false),
                reverbPreset = ReverbPreset.fromId(o.optInt("reverbPreset", 0)),
                forceGlobalMix = o.optBoolean("forceGlobalMix", false),
                frameDurationMs = o.optDouble("frameDurationMs", 10.0).toFloat().coerceIn(5f, 30f),
                language = o.optString("language", "vi").let { if (it == "en") "en" else "vi" }
            )
        }.getOrDefault(EqualizerSettings())
    }

    fun saveSettings(s: EqualizerSettings) {
        val o = JSONObject().apply {
            put("eqEnabled", s.eqEnabled)
            put("isTenBand", s.isTenBand)
            put("legacyMode", s.legacyMode)
            put("selectedPresetId", s.selectedPresetId)
            put("gains10Db", s.gains10Db.toJsonArray())
            put("gains5Db", s.gains5Db.toJsonArray())
            put("bassBoostEnabled", s.bassBoostEnabled)
            put("bassBoostFreqHz", s.bassBoostFreqHz)
            put("bassBoostGainDb", s.bassBoostGainDb.toDouble())
            put("bassBoostMaxGainDb", s.bassBoostMaxGainDb.toDouble())
            put("mbcMode", s.mbcMode.id)
            put("loudnessEnabled", s.loudnessEnabled)
            put("loudnessGainDb", s.loudnessGainDb.toDouble())
            put("loudnessMaxGainDb", s.loudnessMaxGainDb.toDouble())
            put("balanceEnabled", s.balanceEnabled)
            put("channelBalance", s.channelBalance.toDouble())
            put("virtualizerEnabled", s.virtualizerEnabled)
            put("virtualizerStrength", s.virtualizerStrength)
            put("reverbEnabled", s.reverbEnabled)
            put("reverbPreset", s.reverbPreset.presetId.toInt())
            put("forceGlobalMix", s.forceGlobalMix)
            put("frameDurationMs", s.frameDurationMs.toDouble())
            put("language", s.language)
        }
        stateFile.writeText(o.toString(2))
    }

    fun loadDeviceProfiles(): Map<String, String> {
        if (!deviceMapFile.exists()) return emptyMap()
        return runCatching {
            val o = JSONObject(deviceMapFile.readText())
            buildMap {
                val keys = o.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, o.getString(key))
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveDeviceProfiles(map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        deviceMapFile.writeText(o.toString(2))
    }

    fun exportBackup(
        output: OutputStream,
        settings: EqualizerSettings,
        customPresets: List<EqPreset>,
        deviceProfiles: Map<String, String>
    ) {
        val root = JSONObject().apply {
            put("schemaVersion", 1)
            put("app", "MPSound Pro")
            put("exportedAtEpochMs", System.currentTimeMillis())
            put("activeSettings", JSONObject().apply {
                put("eqEnabled", settings.eqEnabled)
                put("isTenBand", settings.isTenBand)
                put("selectedPresetId", settings.selectedPresetId)
                put("gains10Db", settings.gains10Db.toJsonArray())
                put("gains5Db", settings.gains5Db.toJsonArray())
                put("bassBoostEnabled", settings.bassBoostEnabled)
                put("bassBoostFreqHz", settings.bassBoostFreqHz)
                put("bassBoostGainDb", settings.bassBoostGainDb.toDouble())
                put("mbcMode", settings.mbcMode.id)
                put("loudnessEnabled", settings.loudnessEnabled)
                put("loudnessGainDb", settings.loudnessGainDb.toDouble())
                put("balanceEnabled", settings.balanceEnabled)
                put("channelBalance", settings.channelBalance.toDouble())
                put("virtualizerEnabled", settings.virtualizerEnabled)
                put("virtualizerStrength", settings.virtualizerStrength)
                put("reverbEnabled", settings.reverbEnabled)
                put("reverbPreset", settings.reverbPreset.presetId.toInt())
            })
            val customArr = JSONArray()
            customPresets.filter { it.isCustom }.forEach { customArr.put(serializeCustomPreset(it)) }
            put("customPresets", customArr)
            val devObj = JSONObject()
            deviceProfiles.forEach { (k, v) -> devObj.put(k, v) }
            put("deviceProfiles", devObj)
        }
        output.bufferedWriter().use { it.write(root.toString(2)) }
    }

    data class RestoredBackup(
        val customPresets: List<EqPreset>,
        val deviceProfiles: Map<String, String>,
        val importedSettings: EqualizerSettings?
    )

    fun importBackup(input: InputStream, currentSettings: EqualizerSettings): RestoredBackup {
        val text = input.bufferedReader().use { it.readText() }
        val root = JSONObject(text)
        val presets = buildList {
            val arr = root.optJSONArray("customPresets")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    add(parseCustomPreset(arr.getJSONObject(i)))
                }
            }
        }
        val devMap = buildMap {
            val devObj = root.optJSONObject("deviceProfiles")
            if (devObj != null) {
                val keys = devObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    put(k, devObj.getString(k))
                }
            }
        }
        val sObj = root.optJSONObject("activeSettings")
        val restoredSettings = if (sObj != null) {
            val g10 = sObj.optJSONArray("gains10Db")?.toFloatList(10) ?: currentSettings.gains10Db
            val g5 = sObj.optJSONArray("gains5Db")?.toFloatList(5) ?: EqBandDefinitions.convert10To5(g10)
            currentSettings.copy(
                eqEnabled = sObj.optBoolean("eqEnabled", currentSettings.eqEnabled),
                isTenBand = sObj.optBoolean("isTenBand", currentSettings.isTenBand),
                selectedPresetId = sObj.optString("selectedPresetId", currentSettings.selectedPresetId),
                gains10Db = g10,
                gains5Db = g5,
                bassBoostEnabled = sObj.optBoolean("bassBoostEnabled", currentSettings.bassBoostEnabled),
                bassBoostFreqHz = sObj.optInt("bassBoostFreqHz", currentSettings.bassBoostFreqHz).coerceIn(10, 150),
                bassBoostGainDb = sObj.optDouble("bassBoostGainDb", currentSettings.bassBoostGainDb.toDouble()).toFloat().coerceIn(0f, 30f),
                mbcMode = MbcMode.fromId(sObj.optString("mbcMode", currentSettings.mbcMode.id)),
                loudnessEnabled = sObj.optBoolean("loudnessEnabled", currentSettings.loudnessEnabled),
                loudnessGainDb = sObj.optDouble("loudnessGainDb", currentSettings.loudnessGainDb.toDouble()).toFloat().coerceIn(0f, 30f),
                balanceEnabled = sObj.optBoolean("balanceEnabled", currentSettings.balanceEnabled),
                channelBalance = sObj.optDouble("channelBalance", currentSettings.channelBalance.toDouble()).toFloat().coerceIn(-1f, 1f),
                virtualizerEnabled = sObj.optBoolean("virtualizerEnabled", currentSettings.virtualizerEnabled),
                virtualizerStrength = sObj.optInt("virtualizerStrength", currentSettings.virtualizerStrength).coerceIn(0, 1000),
                reverbEnabled = sObj.optBoolean("reverbEnabled", currentSettings.reverbEnabled),
                reverbPreset = ReverbPreset.fromId(sObj.optInt("reverbPreset", currentSettings.reverbPreset.presetId.toInt()))
            )
        } else {
            null
        }
        return RestoredBackup(presets, devMap, restoredSettings)
    }

    private fun serializeCustomPreset(preset: EqPreset): JSONObject = JSONObject().apply {
        put("id", preset.id)
        put("name", preset.name)
        put("category", "custom")
        put("gains10Db", preset.gains10Db.toJsonArray())
        put("gains5Db", preset.gains5Db.toJsonArray())
        preset.bassBoostEnabled?.let { put("bassBoostEnabled", it) }
        preset.bassBoostFreqHz?.let { put("bassBoostFreqHz", it) }
        preset.bassBoostGainDb?.let { put("bassBoostGainDb", it.toDouble()) }
        preset.mbcMode?.let { put("mbcMode", it.id) }
        preset.loudnessEnabled?.let { put("loudnessEnabled", it) }
        preset.loudnessGainDb?.let { put("loudnessGainDb", it.toDouble()) }
        preset.balanceEnabled?.let { put("balanceEnabled", it) }
        preset.channelBalance?.let { put("channelBalance", it.toDouble()) }
        preset.virtualizerEnabled?.let { put("virtualizerEnabled", it) }
        preset.virtualizerStrength?.let { put("virtualizerStrength", it) }
        preset.reverbEnabled?.let { put("reverbEnabled", it) }
        preset.reverbPreset?.let { put("reverbPreset", it.presetId.toInt()) }
    }

    private fun parseCustomPreset(o: JSONObject): EqPreset {
        val g10 = o.getJSONArray("gains10Db").toFloatList(10)
        val g5 = o.optJSONArray("gains5Db")?.toFloatList(5) ?: EqBandDefinitions.convert10To5(g10)
        return EqPreset(
            id = o.getString("id"),
            name = o.getString("name"),
            category = "custom",
            gains10Db = g10,
            gains5Db = g5,
            isCustom = true,
            bassBoostEnabled = if (o.has("bassBoostEnabled")) o.getBoolean("bassBoostEnabled") else null,
            bassBoostFreqHz = if (o.has("bassBoostFreqHz")) o.getInt("bassBoostFreqHz") else null,
            bassBoostGainDb = if (o.has("bassBoostGainDb")) o.getDouble("bassBoostGainDb").toFloat() else null,
            mbcMode = if (o.has("mbcMode")) MbcMode.fromId(o.getString("mbcMode")) else null,
            loudnessEnabled = if (o.has("loudnessEnabled")) o.getBoolean("loudnessEnabled") else null,
            loudnessGainDb = if (o.has("loudnessGainDb")) o.getDouble("loudnessGainDb").toFloat() else null,
            balanceEnabled = if (o.has("balanceEnabled")) o.getBoolean("balanceEnabled") else null,
            channelBalance = if (o.has("channelBalance")) o.getDouble("channelBalance").toFloat() else null,
            virtualizerEnabled = if (o.has("virtualizerEnabled")) o.getBoolean("virtualizerEnabled") else null,
            virtualizerStrength = if (o.has("virtualizerStrength")) o.getInt("virtualizerStrength") else null,
            reverbEnabled = if (o.has("reverbEnabled")) o.getBoolean("reverbEnabled") else null,
            reverbPreset = if (o.has("reverbPreset")) ReverbPreset.fromId(o.getInt("reverbPreset")) else null
        )
    }

    private fun JSONArray.toFloatList(expectedSize: Int): List<Float> =
        List(expectedSize) { idx ->
            if (idx < length()) getDouble(idx).toFloat().coerceIn(-15f, 15f) else 0f
        }

    private fun List<Float>.toJsonArray(): JSONArray {
        val arr = JSONArray()
        forEach { arr.put(it.toDouble()) }
        return arr
    }
}
