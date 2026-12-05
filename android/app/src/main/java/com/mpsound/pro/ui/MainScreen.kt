package com.mpsound.pro.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mpsound.pro.audio.AudioEngineController
import com.mpsound.pro.model.EqPreset
import com.mpsound.pro.model.MbcMode
import com.mpsound.pro.model.ReverbPreset
import com.mpsound.pro.ui.components.AmbientWaveBackground
import com.mpsound.pro.ui.components.EqCurveAndFaders
import com.mpsound.pro.ui.i18n.AppI18n
import com.mpsound.pro.ui.theme.StudioColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun MainScreen(
    onRequestBackup: () -> Unit,
    onRequestRestore: () -> Unit,
    statusBannerMessage: String?
) {
    val settings by AudioEngineController.settings.collectAsState()
    val session by AudioEngineController.sessionStatus.collectAsState()
    val presets by AudioEngineController.presets.collectAsState()
    val deviceProfiles by AudioEngineController.deviceProfiles.collectAsState()

    val strings = remember(settings.language) { AppI18n.of(settings.language) }

    var showSaveDialog by remember { mutableStateOf(false) }
    var customNameInput by remember { mutableStateOf("") }

    val avgAbsGain = settings.activeGains().map { abs(it) }.average().toFloat()
    val ambientEnergy = if (settings.hasAnyActiveEffect()) {
        (0.28f + (avgAbsGain / 15f) * 0.45f + if (settings.bassBoostEnabled) 0.18f else 0f).coerceIn(0.2f, 1.0f)
    } else {
        0.12f
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientWaveBackground(energy = ambientEnergy)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header with VI | EN toggle + SAF Backup/Restore
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Equalizer,
                            contentDescription = null,
                            tint = StudioColors.Cyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "MPSound Pro",
                            color = StudioColors.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = if (session.usingDynamicsProcessing) {
                            strings.engineDynamicsSub
                        } else {
                            strings.engineLegacySub
                        },
                        color = StudioColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LanguageTogglePill(
                        currentLang = settings.language,
                        onSelect = { lang ->
                            AudioEngineController.updateSettings { it.copy(language = lang) }
                        }
                    )
                    IconButton(onClick = onRequestBackup, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Upload,
                            contentDescription = strings.backupTooltip,
                            tint = StudioColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onRequestRestore, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = strings.restoreTooltip,
                            tint = StudioColors.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Status pills: Active Device + Active Session
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val devIcon = when {
                    session.activeDeviceKey.startsWith("BT:") -> Icons.Rounded.BluetoothAudio
                    session.activeDeviceKey == "WIRED" -> Icons.Rounded.Headphones
                    else -> Icons.Rounded.Speaker
                }
                val deviceDisplay = when (session.activeDeviceKey) {
                    "SPEAKER" -> strings.deviceSpeaker
                    "WIRED" -> if (session.activeDeviceLabel.contains("USB", ignoreCase = true)) {
                        strings.usbAudio
                    } else {
                        strings.wiredHeadphones
                    }
                    else -> session.activeDeviceLabel
                }
                StatusPill(
                    icon = devIcon,
                    text = deviceDisplay,
                    accent = StudioColors.Cyan,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    icon = Icons.Rounded.Equalizer,
                    text = if (settings.forceGlobalMix || session.sessionId == 0) {
                        strings.globalMix
                    } else {
                        session.packageName.substringAfterLast('.')
                    },
                    accent = if (session.isEngineActive) StudioColors.Emerald else StudioColors.TextSecondary,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!statusBannerMessage.isNullOrBlank() || !session.lastError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioColors.SurfaceElevated.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, StudioColors.Amber.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusBannerMessage ?: session.lastError.orEmpty(),
                        color = StudioColors.Amber,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Presets Card (24 built-in + Custom + Per-device binding)
            StudioGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.presetsCount(presets.size),
                        color = StudioColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val boundPresetId = deviceProfiles[session.activeDeviceKey]
                        val isBoundToCurrent = boundPresetId == settings.selectedPresetId
                        TextButton(
                            onClick = {
                                AudioEngineController.bindPresetToCurrentDevice(
                                    if (isBoundToCurrent) null else settings.selectedPresetId
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = if (isBoundToCurrent) strings.autoApplied else strings.bindToDevice,
                                color = if (isBoundToCurrent) StudioColors.Emerald else StudioColors.Cyan,
                                fontSize = 12.sp
                            )
                        }
                        IconButton(
                            onClick = {
                                customNameInput = ""
                                showSaveDialog = true
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = strings.saveCustomTooltip,
                                tint = StudioColors.Cyan
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { preset ->
                        val selected = preset.id == settings.selectedPresetId
                        PresetChip(
                            preset = preset,
                            selected = selected,
                            onClick = { AudioEngineController.applyPreset(preset.id) },
                            onDelete = if (preset.isCustom) {
                                { AudioEngineController.deleteCustomPreset(preset.id) }
                            } else {
                                null
                            }
                        )
                    }
                }
            }

            // Graphic Equalizer Card (Live Curve + 10/5-Band Faders)
            StudioGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = strings.graphicEqTitle,
                            color = StudioColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        BandModeToggle(
                            isTenBand = settings.isTenBand,
                            enabled = !settings.legacyMode,
                            onSelect = { tenBand ->
                                AudioEngineController.updateSettings { it.copy(isTenBand = tenBand) }
                            }
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { AudioEngineController.applyPreset("flat") },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = strings.resetFlatTooltip,
                                tint = StudioColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        StudioSwitch(
                            checked = settings.eqEnabled,
                            onCheckedChange = { enabled ->
                                AudioEngineController.updateSettings { it.copy(eqEnabled = enabled) }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                EqCurveAndFaders(
                    isTenBand = settings.isTenBand && !settings.legacyMode,
                    eqEnabled = settings.eqEnabled,
                    gainsDb = if (settings.isTenBand && !settings.legacyMode) settings.gains10Db else settings.gains5Db,
                    bassBoostEnabled = settings.bassBoostEnabled,
                    bassBoostFreqHz = settings.bassBoostFreqHz,
                    bassBoostGainDb = settings.bassBoostGainDb,
                    onBandGainChange = { idx, gain -> AudioEngineController.setBandGain(idx, gain) }
                )
            }

            // Multi-Band Compressor (3-Mode Upgrade)
            StudioGlassCard {
                Text(
                    text = strings.mbcTitle,
                    color = StudioColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = strings.mbcModeDesc(settings.mbcMode),
                    color = StudioColors.TextSecondary,
                    fontSize = 11.5.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MbcMode.entries.forEach { mode ->
                        val active = settings.mbcMode == mode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) StudioColors.Cyan.copy(alpha = 0.2f) else StudioColors.SurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (active) StudioColors.Cyan else StudioColors.Border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    AudioEngineController.updateSettings { it.copy(mbcMode = mode) }
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 10.dp)
                            ) {
                                Text(
                                    text = strings.mbcModeLabel(mode),
                                    color = if (active) StudioColors.Cyan else StudioColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            // Bass Boost (Pre-EQ Low-Shelf)
            StudioGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = strings.bassBoostTitle,
                            color = StudioColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${settings.bassBoostFreqHz} Hz • +${String.format(Locale.US, "%.1f", settings.bassBoostGainDb)} dB",
                            color = StudioColors.Cyan,
                            fontSize = 12.sp
                        )
                    }
                    StudioSwitch(
                        checked = settings.bassBoostEnabled,
                        onCheckedChange = { on ->
                            AudioEngineController.updateSettings { it.copy(bassBoostEnabled = on) }
                        }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LabeledSlider(
                    label = strings.gainLabel,
                    valueText = String.format(Locale.US, "+%.1f dB", settings.bassBoostGainDb),
                    value = settings.bassBoostGainDb,
                    range = 0f..settings.bassBoostMaxGainDb,
                    onValueChange = { v ->
                        AudioEngineController.updateSettings { it.copy(bassBoostGainDb = (v * 2f).roundToInt() / 2f) }
                    }
                )
                LabeledSlider(
                    label = strings.cutoffFreqLabel,
                    valueText = "${settings.bassBoostFreqHz} Hz",
                    value = settings.bassBoostFreqHz.toFloat(),
                    range = 10f..150f,
                    onValueChange = { v ->
                        val stepped = ((v / 10f).roundToInt() * 10).coerceIn(10, 150)
                        AudioEngineController.updateSettings { it.copy(bassBoostFreqHz = stepped) }
                    }
                )
            }

            // Loudness Booster + Stereo Channel Balance (2-Channel Limiter)
            StudioGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = strings.loudnessLimiterTitle,
                            color = StudioColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = strings.loudnessLimiterSub,
                            color = StudioColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    StudioSwitch(
                        checked = settings.loudnessEnabled,
                        onCheckedChange = { on ->
                            AudioEngineController.updateSettings { it.copy(loudnessEnabled = on) }
                        }
                    )
                }
                LabeledSlider(
                    label = strings.loudnessGainLabel,
                    valueText = String.format(Locale.US, "+%.1f dB", settings.loudnessGainDb),
                    value = settings.loudnessGainDb,
                    range = 0f..settings.loudnessMaxGainDb,
                    onValueChange = { v ->
                        AudioEngineController.updateSettings { it.copy(loudnessGainDb = (v * 2f).roundToInt() / 2f) }
                    }
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.channelBalanceTitle,
                        color = StudioColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                AudioEngineController.updateSettings { it.copy(channelBalance = 0f) }
                            }
                        ) {
                            Text(strings.centerAction, color = StudioColors.Cyan, fontSize = 12.sp)
                        }
                        StudioSwitch(
                            checked = settings.balanceEnabled,
                            onCheckedChange = { on ->
                                AudioEngineController.updateSettings { it.copy(balanceEnabled = on) }
                            }
                        )
                    }
                }
                val balLabel = when {
                    abs(settings.channelBalance) < 0.02f -> strings.balanceCenter
                    settings.channelBalance < 0f -> strings.balanceLeft((abs(settings.channelBalance) * 100).roundToInt())
                    else -> strings.balanceRight((settings.channelBalance * 100).roundToInt())
                }
                LabeledSlider(
                    label = strings.stereoPanLabel,
                    valueText = balLabel,
                    value = settings.channelBalance,
                    range = -1f..1f,
                    onValueChange = { v ->
                        AudioEngineController.updateSettings { it.copy(channelBalance = (v * 20f).roundToInt() / 20f) }
                    }
                )
            }

            // Virtualizer & Reverb Card
            StudioGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.virtualizerTitle,
                        color = StudioColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    StudioSwitch(
                        checked = settings.virtualizerEnabled,
                        onCheckedChange = { on ->
                            AudioEngineController.updateSettings { it.copy(virtualizerEnabled = on) }
                        }
                    )
                }
                LabeledSlider(
                    label = strings.spatialStrengthLabel,
                    valueText = "${(settings.virtualizerStrength / 10)}%",
                    value = settings.virtualizerStrength.toFloat(),
                    range = 0f..1000f,
                    onValueChange = { v ->
                        AudioEngineController.updateSettings { it.copy(virtualizerStrength = v.roundToInt()) }
                    }
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.reverbTitle,
                        color = StudioColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    StudioSwitch(
                        checked = settings.reverbEnabled,
                        onCheckedChange = { on ->
                            AudioEngineController.updateSettings { it.copy(reverbEnabled = on) }
                        }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ReverbPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = settings.reverbPreset == preset,
                            onClick = {
                                AudioEngineController.updateSettings {
                                    it.copy(
                                        reverbPreset = preset,
                                        reverbEnabled = preset != ReverbPreset.NONE
                                    )
                                }
                            },
                            label = { Text(strings.reverbLabel(preset), fontSize = 11.5.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StudioColors.Violet.copy(alpha = 0.25f),
                                selectedLabelColor = StudioColors.TextPrimary
                            )
                        )
                    }
                }
            }

            // Routing & Engine Settings Card
            StudioGlassCard {
                Text(
                    text = strings.routingTitle,
                    color = StudioColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                SettingToggleRow(
                    title = strings.forceGlobalTitle,
                    subtitle = strings.forceGlobalSub,
                    checked = settings.forceGlobalMix,
                    onCheckedChange = { on ->
                        AudioEngineController.updateSettings { it.copy(forceGlobalMix = on) }
                    }
                )
                SettingToggleRow(
                    title = strings.legacyFallbackTitle,
                    subtitle = strings.legacyFallbackSub,
                    checked = settings.legacyMode,
                    onCheckedChange = { on ->
                        AudioEngineController.updateSettings { it.copy(legacyMode = on) }
                    }
                )
                if (deviceProfiles.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = strings.savedDeviceRules,
                        color = StudioColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    deviceProfiles.forEach { (devKey, presetId) ->
                        val presetName = presets.firstOrNull { it.id == presetId }?.name ?: presetId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$devKey → $presetName",
                                color = StudioColors.TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { AudioEngineController.removeDeviceBinding(devKey) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove",
                                    tint = StudioColors.Rose,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = StudioColors.Surface,
            title = { Text(strings.saveDialogTitle, color = StudioColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = customNameInput,
                    onValueChange = { customNameInput = it },
                    label = { Text(strings.presetNameHint) },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        AudioEngineController.saveCustomPreset(customNameInput)
                        showSaveDialog = false
                    }
                ) {
                    Text(strings.saveAction, color = StudioColors.Cyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text(strings.cancelAction, color = StudioColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun LanguageTogglePill(
    currentLang: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(StudioColors.SurfaceElevated)
            .padding(2.dp)
    ) {
        listOf("vi" to "VI", "en" to "EN").forEach { (code, label) ->
            val active = currentLang == code
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (active) StudioColors.Cyan.copy(alpha = 0.25f) else Color.Transparent)
                    .clickable { onSelect(code) }
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Text(
                    text = label,
                    color = if (active) StudioColors.Cyan else StudioColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun StudioGlassCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioColors.SurfaceGlass,
        border = BorderStroke(1.dp, StudioColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
private fun StatusPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioColors.SurfaceGlass,
        border = BorderStroke(1.dp, StudioColors.Border),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(accent, CircleShape)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                color = StudioColors.TextPrimary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PresetChip(
    preset: EqPreset,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val accent = when {
        preset.isCustom -> StudioColors.Emerald
        preset.category == "pro" -> StudioColors.Violet
        else -> StudioColors.Cyan
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent.copy(alpha = 0.22f) else StudioColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) accent else StudioColors.Border),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = preset.name,
                color = if (selected) StudioColors.TextPrimary else StudioColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            if (onDelete != null) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete preset",
                    tint = StudioColors.Rose,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable(onClick = onDelete)
                )
            }
        }
    }
}

@Composable
private fun BandModeToggle(
    isTenBand: Boolean,
    enabled: Boolean,
    onSelect: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(StudioColors.SurfaceElevated)
            .padding(2.dp)
    ) {
        listOf(false to "5B", true to "10B").forEach { (ten, title) ->
            val active = isTenBand == ten
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (active) StudioColors.Cyan.copy(alpha = 0.25f) else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(ten) }
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = title,
                    color = if (active) StudioColors.Cyan else StudioColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = StudioColors.TextSecondary, fontSize = 12.sp)
            Text(
                text = valueText,
                color = StudioColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = StudioColors.Cyan,
                activeTrackColor = StudioColors.Cyan,
                inactiveTrackColor = StudioColors.SurfaceElevated
            )
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, color = StudioColors.TextPrimary, fontSize = 13.sp)
            Text(text = subtitle, color = StudioColors.TextSecondary, fontSize = 11.sp)
        }
        StudioSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun StudioSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = StudioColors.TextPrimary,
            checkedTrackColor = StudioColors.Cyan,
            uncheckedThumbColor = StudioColors.TextSecondary,
            uncheckedTrackColor = StudioColors.SurfaceElevated
        )
    )
}
