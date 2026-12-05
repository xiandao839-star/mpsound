package com.mpsound.pro.ui.i18n

import com.mpsound.pro.model.MbcMode
import com.mpsound.pro.model.ReverbPreset

data class AppStrings(
    val engineDynamicsSub: String,
    val engineLegacySub: String,
    val backupTooltip: String,
    val restoreTooltip: String,
    val globalMix: String,
    val deviceSpeaker: String,
    val wiredHeadphones: String,
    val usbAudio: String,
    val presetsCount: (Int) -> String,
    val autoApplied: String,
    val bindToDevice: String,
    val saveCustomTooltip: String,
    val graphicEqTitle: String,
    val resetFlatTooltip: String,
    val mbcTitle: String,
    val mbcModeLabel: (MbcMode) -> String,
    val mbcModeDesc: (MbcMode) -> String,
    val bassBoostTitle: String,
    val gainLabel: String,
    val cutoffFreqLabel: String,
    val loudnessLimiterTitle: String,
    val loudnessLimiterSub: String,
    val loudnessGainLabel: String,
    val channelBalanceTitle: String,
    val centerAction: String,
    val stereoPanLabel: String,
    val balanceCenter: String,
    val balanceLeft: (Int) -> String,
    val balanceRight: (Int) -> String,
    val virtualizerTitle: String,
    val spatialStrengthLabel: String,
    val reverbTitle: String,
    val reverbLabel: (ReverbPreset) -> String,
    val routingTitle: String,
    val forceGlobalTitle: String,
    val forceGlobalSub: String,
    val legacyFallbackTitle: String,
    val legacyFallbackSub: String,
    val savedDeviceRules: String,
    val saveDialogTitle: String,
    val presetNameHint: String,
    val saveAction: String,
    val cancelAction: String,
    val backupSaved: String,
    val backupFailed: (String) -> String,
    val restoreSuccess: (Int) -> String,
    val restoreFailed: (String) -> String
)

object AppI18n {
    private val vi = AppStrings(
        engineDynamicsSub = "100% Offline • Lõi DynamicsProcessing DSP",
        engineLegacySub = "100% Offline • Lõi AudioFX Chuẩn",
        backupTooltip = "Sao lưu JSON",
        restoreTooltip = "Khôi phục JSON",
        globalMix = "Toàn hệ thống (Global Mix)",
        deviceSpeaker = "Loa ngoài thiết bị",
        wiredHeadphones = "Tai nghe có dây",
        usbAudio = "Âm thanh USB / DAC",
        presetsCount = { n -> "Bộ Preset ($n)" },
        autoApplied = "Đã gắn thiết bị ✓",
        bindToDevice = "Gắn thiết bị này",
        saveCustomTooltip = "Lưu Preset tùy chỉnh",
        graphicEqTitle = "Equalizer Đồ Họa",
        resetFlatTooltip = "Đưa về Phẳng (Flat)",
        mbcTitle = "Bộ Nén Đa Dải (MBC 3 Băng)",
        mbcModeLabel = { mode ->
            when (mode) {
                MbcMode.OFF -> "Tắt"
                MbcMode.STUDIO_PUNCH -> "Studio Punch"
                MbcMode.NIGHT_MODE -> "Ban Đêm"
            }
        },
        mbcModeDesc = { mode ->
            when (mode) {
                MbcMode.OFF -> "Âm thanh nguyên bản không nén động"
                MbcMode.STUDIO_PUNCH -> "Âm dày, chắc lực và rõ nét 3 dải tần"
                MbcMode.NIGHT_MODE -> "Cân bằng âm lượng êm dịu khi nghe nhỏ ban đêm"
            }
        },
        bassBoostTitle = "Tăng Bass (Pre-EQ)",
        gainLabel = "Độ lợi (Gain)",
        cutoffFreqLabel = "Tần số cắt",
        loudnessLimiterTitle = "Tăng Âm Lượng & Limiter",
        loudnessLimiterSub = "Limiter chống méo / vỡ tiếng tự động",
        loudnessGainLabel = "Độ lớn (Loudness)",
        channelBalanceTitle = "Cân Bằng Kênh (Trái / Phải)",
        centerAction = "Giữa",
        stereoPanLabel = "Cân bằng Stereo",
        balanceCenter = "Giữa (L 100% / R 100%)",
        balanceLeft = { pct -> "Trái $pct%" },
        balanceRight = { pct -> "Phải $pct%" },
        virtualizerTitle = "Âm Thanh Vòm 3D (Binaural)",
        spatialStrengthLabel = "Độ rộng không gian",
        reverbTitle = "Hiệu Ứng Vang Phòng (Reverb)",
        reverbLabel = { p ->
            when (p) {
                ReverbPreset.NONE -> "Tắt"
                ReverbPreset.SMALL_ROOM -> "Phòng nhỏ"
                ReverbPreset.MEDIUM_ROOM -> "Phòng vừa"
                ReverbPreset.LARGE_ROOM -> "Phòng lớn"
                ReverbPreset.MEDIUM_HALL -> "Hội trường vừa"
                ReverbPreset.LARGE_HALL -> "Hội trường lớn"
            }
        },
        routingTitle = "Định Tuyến & Cài Đặt Lõi Âm",
        forceGlobalTitle = "Ép Global Mix (sessionId = 0)",
        forceGlobalSub = "Áp dụng đồng nhất cho YouTube, game & mọi ứng dụng",
        legacyFallbackTitle = "Chế độ AudioFX dự phòng (Legacy)",
        legacyFallbackSub = "Dùng EQ 5 dải cũ nếu máy không hỗ trợ DynamicsProcessing",
        savedDeviceRules = "Quy tắc tự động áp Preset theo thiết bị",
        saveDialogTitle = "Lưu Preset Tùy Chỉnh",
        presetNameHint = "Tên Preset",
        saveAction = "Lưu",
        cancelAction = "Hủy",
        backupSaved = "Đã sao lưu tệp JSON thành công.",
        backupFailed = { err -> "Sao lưu thất bại: $err" },
        restoreSuccess = { n -> "Đã khôi phục sao lưu ($n preset tùy chỉnh)." },
        restoreFailed = { err -> "Khôi phục thất bại: $err" }
    )

    private val en = AppStrings(
        engineDynamicsSub = "100% Offline • DynamicsProcessing DSP",
        engineLegacySub = "100% Offline • AudioFX Engine",
        backupTooltip = "Backup JSON",
        restoreTooltip = "Restore JSON",
        globalMix = "Global Mix",
        deviceSpeaker = "Device Speaker",
        wiredHeadphones = "Wired Headphones",
        usbAudio = "USB Audio",
        presetsCount = { n -> "Presets ($n)" },
        autoApplied = "Auto-Applied ✓",
        bindToDevice = "Bind to Device",
        saveCustomTooltip = "Save Custom Preset",
        graphicEqTitle = "Graphic Equalizer",
        resetFlatTooltip = "Reset Flat",
        mbcTitle = "Multi-Band Compressor (MBC)",
        mbcModeLabel = { it.label },
        mbcModeDesc = { it.description },
        bassBoostTitle = "Bass Boost (Pre-EQ)",
        gainLabel = "Gain",
        cutoffFreqLabel = "Cutoff Frequency",
        loudnessLimiterTitle = "Loudness & Limiter",
        loudnessLimiterSub = "True anti-clipping Limiter post-gain",
        loudnessGainLabel = "Loudness Gain",
        channelBalanceTitle = "Channel Balance (L / R)",
        centerAction = "Center",
        stereoPanLabel = "Stereo Pan",
        balanceCenter = "Center (L 100% / R 100%)",
        balanceLeft = { pct -> "Left $pct%" },
        balanceRight = { pct -> "Right $pct%" },
        virtualizerTitle = "3D Virtualizer (Binaural)",
        spatialStrengthLabel = "Spatial Strength",
        reverbTitle = "Room Reverb",
        reverbLabel = { it.label },
        routingTitle = "Engine & Session Routing",
        forceGlobalTitle = "Force Global Mix (sessionId = 0)",
        forceGlobalSub = "Apply to YouTube, games & all apps uniformly",
        legacyFallbackTitle = "Legacy AudioFX Fallback Mode",
        legacyFallbackSub = "Use 5-band Equalizer/BassBoost if device rejects DynamicsProcessing",
        savedDeviceRules = "Saved Device Auto-Apply Rules",
        saveDialogTitle = "Save Custom Preset",
        presetNameHint = "Preset Name",
        saveAction = "Save",
        cancelAction = "Cancel",
        backupSaved = "Backup saved successfully.",
        backupFailed = { err -> "Backup failed: $err" },
        restoreSuccess = { n -> "Restored backup ($n custom presets)." },
        restoreFailed = { err -> "Restore failed: $err" }
    )

    fun of(lang: String): AppStrings = if (lang == "en") en else vi
}
