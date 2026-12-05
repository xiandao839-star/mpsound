package com.mpsound.pro.model

enum class MbcMode(val id: String, val label: String, val description: String) {
    OFF("off", "Off", "Uncompressed transparent output"),
    STUDIO_PUNCH("studio_punch", "Studio Punch", "Tight 3-band punch & clarity"),
    NIGHT_MODE("night_mode", "Night Mode", "Smooth dynamic leveling for low volume");

    companion object {
        fun fromId(id: String?): MbcMode = entries.firstOrNull { it.id == id } ?: OFF
    }
}

enum class ReverbPreset(val presetId: Short, val label: String) {
    NONE(0, "None"),
    SMALL_ROOM(1, "Small Room"),
    MEDIUM_ROOM(2, "Medium Room"),
    LARGE_ROOM(3, "Large Room"),
    MEDIUM_HALL(4, "Medium Hall"),
    LARGE_HALL(5, "Large Hall");

    companion object {
        fun fromId(id: Int): ReverbPreset = entries.firstOrNull { it.presetId.toInt() == id } ?: NONE
    }
}

data class EqPreset(
    val id: String,
    val name: String,
    val category: String,
    val gains10Db: List<Float>,
    val gains5Db: List<Float>,
    val isCustom: Boolean = false,
    val bassBoostEnabled: Boolean? = null,
    val bassBoostFreqHz: Int? = null,
    val bassBoostGainDb: Float? = null,
    val mbcMode: MbcMode? = null,
    val loudnessEnabled: Boolean? = null,
    val loudnessGainDb: Float? = null,
    val balanceEnabled: Boolean? = null,
    val channelBalance: Float? = null,
    val virtualizerEnabled: Boolean? = null,
    val virtualizerStrength: Int? = null,
    val reverbEnabled: Boolean? = null,
    val reverbPreset: ReverbPreset? = null
)

data class EqualizerSettings(
    val eqEnabled: Boolean = true,
    val isTenBand: Boolean = true,
    val legacyMode: Boolean = false,
    val selectedPresetId: String = "flat",
    val gains10Db: List<Float> = List(10) { 0f },
    val gains5Db: List<Float> = List(5) { 0f },
    val bassBoostEnabled: Boolean = false,
    val bassBoostFreqHz: Int = 80,
    val bassBoostGainDb: Float = 4.5f,
    val bassBoostMaxGainDb: Float = 15f,
    val mbcMode: MbcMode = MbcMode.OFF,
    val loudnessEnabled: Boolean = false,
    val loudnessGainDb: Float = 0f,
    val loudnessMaxGainDb: Float = 20f,
    val balanceEnabled: Boolean = false,
    val channelBalance: Float = 0f, // -1.0f (Full Left) .. +1.0f (Full Right)
    val virtualizerEnabled: Boolean = false,
    val virtualizerStrength: Int = 0, // 0 .. 1000
    val reverbEnabled: Boolean = false,
    val reverbPreset: ReverbPreset = ReverbPreset.NONE,
    val forceGlobalMix: Boolean = false,
    val frameDurationMs: Float = 10f,
    val language: String = "vi"
) {
    fun hasAnyActiveEffect(): Boolean =
        eqEnabled || bassBoostEnabled || mbcMode != MbcMode.OFF ||
            loudnessEnabled || balanceEnabled || virtualizerEnabled || reverbEnabled

    fun activeGains(): List<Float> = if (isTenBand) gains10Db else gains5Db
}

data class AudioSessionStatus(
    val sessionId: Int = 0,
    val packageName: String = "Global Mix",
    val activeDeviceKey: String = "SPEAKER",
    val activeDeviceLabel: String = "Device Speaker",
    val isEngineActive: Boolean = false,
    val usingDynamicsProcessing: Boolean = false,
    val lastError: String? = null
)

object EqBandDefinitions {
    val BANDS_10_HZ = listOf(31.25f, 62.5f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val BANDS_10_DP_CUTOFF_HZ = listOf(31.25f, 62.5f, 145f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val BANDS_10_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val BANDS_5_HZ = listOf(60f, 230f, 910f, 3600f, 14000f)
    val BANDS_5_LABELS = listOf("60Hz", "230Hz", "910Hz", "3.6k", "14k")

    fun convert5To10(gains5: List<Float>): List<Float> {
        if (gains5.size != 5) return List(10) { 0f }
        val step01 = (gains5[1] - gains5[0]) / 3f
        return listOf(
            gains5[0],
            gains5[0] + step01,
            gains5[0] + step01 * 2f,
            gains5[1],
            (gains5[1] + gains5[2]) / 2f,
            gains5[2],
            (gains5[2] + gains5[3]) / 2f,
            gains5[3],
            (gains5[3] + gains5[4]) / 2f,
            gains5[4]
        )
    }

    fun convert10To5(gains10: List<Float>): List<Float> {
        if (gains10.size != 10) return List(5) { 0f }
        return listOf(
            (gains10[0] + gains10[1]) / 2f,
            (gains10[2] + gains10[3]) / 2f,
            (gains10[4] + gains10[5]) / 2f,
            (gains10[6] + gains10[7]) / 2f,
            (gains10[8] + gains10[9]) / 2f
        )
    }
}
