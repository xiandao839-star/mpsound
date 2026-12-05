package com.mpsound.pro.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import androidx.annotation.RequiresApi
import com.mpsound.pro.model.EqBandDefinitions
import com.mpsound.pro.model.EqualizerSettings
import com.mpsound.pro.model.MbcMode
import kotlin.math.roundToInt

/**
 * Upgraded Dual-Engine AudioFX processor:
 * - Primary (API >= 28): DynamicsProcessing with Pre-EQ (Bass Boost), 3-band MBC (Off / Studio Punch / Night Mode),
 *   Post-EQ (10-band or 5-band), and 2-channel Limiter (Loudness + L/R Balance + Clipping Protection).
 * - Parallel: Virtualizer (Binaural) + PresetReverb (6 rooms).
 * - Fallback (API < 28 or Legacy Mode): Equalizer + BassBoost + LoudnessEnhancer + Virtualizer + PresetReverb.
 */
class AudioFxEngine {

    private val lock = Any()

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var legacyEqualizer: Equalizer? = null
    private var legacyBassBoost: BassBoost? = null
    private var legacyLoudness: LoudnessEnhancer? = null
    private var virtualizer: Virtualizer? = null
    private var presetReverb: PresetReverb? = null

    private var boundSessionId: Int = Int.MIN_VALUE
    private var boundBandCount: Int = -1
    private var boundFrameDurationMs: Float = -1f
    private var boundLegacyMode: Boolean = false

    data class ApplyResult(
        val active: Boolean,
        val usingDynamicsProcessing: Boolean,
        val error: String? = null
    )

    fun apply(sessionId: Int, settings: EqualizerSettings): ApplyResult = synchronized(lock) {
        if (!settings.hasAnyActiveEffect()) {
            releaseAllLocked()
            return ApplyResult(active = false, usingDynamicsProcessing = false)
        }

        val effectiveSession = if (settings.forceGlobalMix) 0 else sessionId
        val useDynamics = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !settings.legacyMode
        val bandCount = if (settings.isTenBand && useDynamics) 10 else 5

        return try {
            if (useDynamics) {
                applyDynamicsProcessingLocked(effectiveSession, bandCount, settings)
            } else {
                applyLegacyEffectsLocked(effectiveSession, settings)
            }
            applyParallelVirtualizerLocked(effectiveSession, settings)
            applyParallelReverbLocked(effectiveSession, settings)
            ApplyResult(active = true, usingDynamicsProcessing = useDynamics)
        } catch (t: Throwable) {
            ApplyResult(
                active = false,
                usingDynamicsProcessing = useDynamics,
                error = t.message ?: t.javaClass.simpleName
            )
        }
    }

    fun release() = synchronized(lock) {
        releaseAllLocked()
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun applyDynamicsProcessingLocked(
        sessionId: Int,
        bandCount: Int,
        settings: EqualizerSettings
    ) {
        releaseLegacyOnlyLocked()

        val needsRebuild = dynamicsProcessing == null ||
            boundLegacyMode ||
            boundSessionId != sessionId ||
            boundBandCount != bandCount ||
            boundFrameDurationMs != settings.frameDurationMs

        if (needsRebuild) {
            releaseDynamicsOnlyLocked()
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2, // Stereo channels for independent L/R Balance + Limiter
                true, 1, // Pre-EQ: 1 band Bass Boost
                true, 3, // MBC: 3-band dynamic compressor
                true, bandCount, // Post-EQ: 10-band or 5-band Graphic EQ
                true // Limiter: Loudness + Channel Balance + anti-clipping
            )
                .setPreferredFrameDuration(settings.frameDurationMs.coerceIn(5f, 30f))
                .build()

            dynamicsProcessing = DynamicsProcessing(Int.MAX_VALUE, sessionId, config).apply {
                enabled = true
            }
            boundSessionId = sessionId
            boundBandCount = bandCount
            boundFrameDurationMs = settings.frameDurationMs
            boundLegacyMode = false
        }

        val dp = dynamicsProcessing ?: return

        // 1. Pre-EQ (1-band Low-Shelf Bass Boost)
        val preEq = DynamicsProcessing.Eq(true, settings.bassBoostEnabled, 1)
        val preBand = preEq.getBand(0)
        preBand.isEnabled = settings.bassBoostEnabled
        preBand.cutoffFrequency = settings.bassBoostFreqHz.coerceIn(10, 150).toFloat()
        preBand.gain = if (settings.bassBoostEnabled) {
            settings.bassBoostGainDb.coerceIn(0f, settings.bassBoostMaxGainDb)
        } else {
            0f
        }
        dp.setPreEqAllChannelsTo(preEq)

        // 2. Multi-Band Compressor (3 bands: Low <= 200Hz, Mid <= 3000Hz, High <= 20000Hz)
        val mbcActive = settings.mbcMode != MbcMode.OFF
        val mbc = DynamicsProcessing.Mbc(true, mbcActive, 3)
        configureMbcBands(mbc, settings.mbcMode)
        dp.setMbcAllChannelsTo(mbc)

        // 3. Post-EQ (10-band or 5-band Graphic EQ)
        val postEq = DynamicsProcessing.Eq(true, settings.eqEnabled, bandCount)
        val cutoffs = if (bandCount == 10) EqBandDefinitions.BANDS_10_DP_CUTOFF_HZ else EqBandDefinitions.BANDS_5_HZ
        val gains = if (bandCount == 10) settings.gains10Db else settings.gains5Db
        for (i in 0 until bandCount) {
            val band = postEq.getBand(i)
            band.isEnabled = settings.eqEnabled
            band.cutoffFrequency = cutoffs[i]
            band.gain = if (settings.eqEnabled) {
                gains.getOrElse(i) { 0f }.coerceIn(-15f, 15f)
            } else {
                0f
            }
        }
        dp.setPostEqAllChannelsTo(postEq)

        // 4. Stereo Limiter (Channel 0 = Left, Channel 1 = Right)
        val loudnessDb = if (settings.loudnessEnabled) {
            settings.loudnessGainDb.coerceIn(0f, settings.loudnessMaxGainDb)
        } else {
            0f
        }
        val pan = if (settings.balanceEnabled) settings.channelBalance.coerceIn(-1f, 1f) else 0f
        val leftAttenuation = if (pan > 0f) -20f * pan else 0f
        val rightAttenuation = if (pan < 0f) 20f * pan else 0f

        val leftLimiter = DynamicsProcessing.Limiter(
            true, true, 0,
            2.0f, 60.0f, 10.0f, -1.0f,
            loudnessDb + leftAttenuation
        )
        val rightLimiter = DynamicsProcessing.Limiter(
            true, true, 0,
            2.0f, 60.0f, 10.0f, -1.0f,
            loudnessDb + rightAttenuation
        )
        dp.setLimiterByChannelIndex(0, leftLimiter)
        dp.setLimiterByChannelIndex(1, rightLimiter)
        dp.enabled = true
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun configureMbcBands(mbc: DynamicsProcessing.Mbc, mode: MbcMode) {
        val cutoffs = floatArrayOf(200f, 3000f, 20000f)
        when (mode) {
            MbcMode.OFF -> {
                for (i in 0..2) {
                    val b = mbc.getBand(i)
                    b.isEnabled = false
                    b.cutoffFrequency = cutoffs[i]
                    b.preGain = 0f
                    b.postGain = 0f
                }
            }
            MbcMode.STUDIO_PUNCH -> {
                val attacks = floatArrayOf(8f, 6f, 4f)
                val releases = floatArrayOf(90f, 80f, 60f)
                val ratios = floatArrayOf(2.6f, 2.4f, 2.2f)
                val thresholds = floatArrayOf(-18f, -16f, -14f)
                val postGains = floatArrayOf(2.0f, 1.5f, 1.0f)
                for (i in 0..2) {
                    val b = mbc.getBand(i)
                    b.isEnabled = true
                    b.cutoffFrequency = cutoffs[i]
                    b.attackTime = attacks[i]
                    b.releaseTime = releases[i]
                    b.ratio = ratios[i]
                    b.threshold = thresholds[i]
                    b.kneeWidth = 6f
                    b.noiseGateThreshold = -70f
                    b.expanderRatio = 1f
                    b.preGain = 0f
                    b.postGain = postGains[i]
                }
            }
            MbcMode.NIGHT_MODE -> {
                val attacks = floatArrayOf(5f, 4f, 3f)
                val releases = floatArrayOf(140f, 120f, 100f)
                val ratios = floatArrayOf(5.0f, 5.5f, 4.5f)
                val thresholds = floatArrayOf(-28f, -26f, -24f)
                val postGains = floatArrayOf(4.0f, 3.5f, 2.5f)
                for (i in 0..2) {
                    val b = mbc.getBand(i)
                    b.isEnabled = true
                    b.cutoffFrequency = cutoffs[i]
                    b.attackTime = attacks[i]
                    b.releaseTime = releases[i]
                    b.ratio = ratios[i]
                    b.threshold = thresholds[i]
                    b.kneeWidth = 10f
                    b.noiseGateThreshold = -75f
                    b.expanderRatio = 1f
                    b.preGain = 0f
                    b.postGain = postGains[i]
                }
            }
        }
    }

    private fun applyLegacyEffectsLocked(sessionId: Int, settings: EqualizerSettings) {
        releaseDynamicsOnlyLocked()

        val needsRebuild = !boundLegacyMode || boundSessionId != sessionId
        if (needsRebuild) {
            releaseLegacyOnlyLocked()
            boundSessionId = sessionId
            boundLegacyMode = true
            boundBandCount = 5
        }

        // Legacy Equalizer
        if (settings.eqEnabled) {
            val eq = legacyEqualizer ?: Equalizer(Int.MAX_VALUE, sessionId).also { legacyEqualizer = it }
            eq.enabled = true
            val hwBands = eq.numberOfBands.toInt().coerceAtLeast(1)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val sourceGains = if (settings.isTenBand) {
                EqBandDefinitions.convert10To5(settings.gains10Db)
            } else {
                settings.gains5Db
            }
            for (i in 0 until hwBands) {
                val mappedIdx = ((i.toFloat() / hwBands) * sourceGains.size).toInt()
                    .coerceIn(0, sourceGains.lastIndex)
                val levelMb = (sourceGains[mappedIdx] * 100f).roundToInt().coerceIn(minMb, maxMb)
                eq.setBandLevel(i.toShort(), levelMb.toShort())
            }
        } else {
            legacyEqualizer?.runCatching { enabled = false; release() }
            legacyEqualizer = null
        }

        // Legacy BassBoost
        if (settings.bassBoostEnabled) {
            val bb = legacyBassBoost ?: BassBoost(Int.MAX_VALUE, sessionId).also { legacyBassBoost = it }
            bb.enabled = true
            val strength = ((settings.bassBoostGainDb / settings.bassBoostMaxGainDb.coerceAtLeast(1f)) * 1000f)
                .roundToInt().coerceIn(0, 1000)
            bb.setStrength(strength.toShort())
        } else {
            legacyBassBoost?.runCatching { enabled = false; release() }
            legacyBassBoost = null
        }

        // Legacy LoudnessEnhancer
        if (settings.loudnessEnabled) {
            val le = legacyLoudness ?: LoudnessEnhancer(sessionId).also { legacyLoudness = it }
            le.enabled = true
            val targetMb = (settings.loudnessGainDb * 100f).roundToInt().coerceIn(0, 3000)
            le.setTargetGain(targetMb)
        } else {
            legacyLoudness?.runCatching { enabled = false; release() }
            legacyLoudness = null
        }
    }

    private fun applyParallelVirtualizerLocked(sessionId: Int, settings: EqualizerSettings) {
        // Android 14+ (API 34) can reject Virtualizer attached directly to global mix session 0
        if (!settings.virtualizerEnabled || (sessionId == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)) {
            virtualizer?.runCatching { enabled = false; release() }
            virtualizer = null
            return
        }
        runCatching {
            val virt = virtualizer ?: Virtualizer(Int.MAX_VALUE, sessionId).also {
                virtualizer = it
                it.runCatching { forceVirtualizationMode(Virtualizer.VIRTUALIZATION_MODE_BINAURAL) }
            }
            virt.enabled = true
            virt.setStrength(settings.virtualizerStrength.coerceIn(0, 1000).toShort())
        }
    }

    private fun applyParallelReverbLocked(sessionId: Int, settings: EqualizerSettings) {
        if (!settings.reverbEnabled || settings.reverbPreset.presetId == 0.toShort()) {
            presetReverb?.runCatching { enabled = false; release() }
            presetReverb = null
            return
        }
        runCatching {
            val rev = presetReverb ?: PresetReverb(Int.MAX_VALUE, sessionId).also { presetReverb = it }
            rev.enabled = true
            rev.preset = settings.reverbPreset.presetId
        }
    }

    private fun releaseDynamicsOnlyLocked() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dynamicsProcessing?.runCatching { enabled = false; release() }
            dynamicsProcessing = null
        }
    }

    private fun releaseLegacyOnlyLocked() {
        legacyEqualizer?.runCatching { enabled = false; release() }
        legacyEqualizer = null
        legacyBassBoost?.runCatching { enabled = false; release() }
        legacyBassBoost = null
        legacyLoudness?.runCatching { enabled = false; release() }
        legacyLoudness = null
    }

    private fun releaseAllLocked() {
        releaseDynamicsOnlyLocked()
        releaseLegacyOnlyLocked()
        virtualizer?.runCatching { enabled = false; release() }
        virtualizer = null
        presetReverb?.runCatching { enabled = false; release() }
        presetReverb = null
        boundSessionId = Int.MIN_VALUE
        boundBandCount = -1
        boundFrameDurationMs = -1f
    }
}
