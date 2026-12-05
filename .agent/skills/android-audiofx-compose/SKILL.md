---
name: android-audiofx-compose
description: Architecture and strict offline privacy rules for the MPSound Android app using Jetpack Compose, AGSL shaders, and upgraded DynamicsProcessing AudioFX.
---

# Android AudioFX & Jetpack Compose Skill

## 1. Strict 100% Offline Privacy Guarantee
- **ZERO** network, ad, analytics, crash-reporting, or tracking dependencies.
- **FORBIDDEN permissions** in `AndroidManifest.xml` (and verified after manifest merge):
  - `android.permission.INTERNET`
  - `android.permission.ACCESS_NETWORK_STATE`
  - `android.permission.ACCESS_WIFI_STATE`
  - `com.google.android.gms.permission.AD_ID`
  - `android.permission.ACCESS_ADSERVICES_*`
  - Legacy `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` (use Storage Access Framework `ActivityResultContracts.CreateDocument` / `OpenDocument` for JSON Backup & Restore).
- **Allowed minimal permissions ONLY:**
  - `android.permission.MODIFY_AUDIO_SETTINGS`
  - `android.permission.FOREGROUND_SERVICE`
  - `android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK`
  - `android.permission.POST_NOTIFICATIONS`
  - `android.permission.BLUETOOTH_CONNECT`

## 2. Upgraded Audio Engine (`DynamicsProcessing` API ≥ 28 + Legacy Fallback)
- Primary Engine on Android 9+ (`Build.VERSION.SDK_INT >= 28` and Legacy Mode off):
  - `DynamicsProcessing.Config.Builder` with `VARIANT_FAVOR_FREQUENCY_RESOLUTION`, `channelCount = 2` (enabling independent stereo L/R balance), `preferredFrameDuration = 10f` (configurable):
    1. **Pre-EQ (1 band):** Low-shelf Bass Boost (`cutoff = 10..150 Hz`, default `80 Hz`; `gain = 0..+15 dB`).
    2. **Multi-Band Compressor (MBC — 3 bands, upgraded over original):** Selectable 3-mode toggle:
       - `Off`: MBC bypassed (`enabled = false`).
       - `Studio Punch`: Tight punchy dynamics (3 bands: Low ≤ 200 Hz, Mid ≤ 3000 Hz, High ≤ 20000 Hz; moderate ratio ~2.5:1–3.0:1, fast attack, clean makeup).
       - `Night Mode`: Smooth late-night dynamic leveling (lower thresholds, higher compression ratio ~4.5:1–6.0:1, soft knee, controlled peaks).
    3. **Post-EQ (10-band or 5-band toggle):**
       - 10-band: `[31.25, 62.5, 145.0 (display 125), 250, 500, 1000, 2000, 4000, 8000, 16000] Hz`, gain `-15.0..+15.0 dB`.
       - 5-band: `[60, 230, 910, 3600, 14000] Hz`, gain `-15.0..+15.0 dB`.
    4. **Limiter (2 independent channels):** Acts as Loudness Booster (`postGain` 0..+20 dB) + L/R Channel Balance (`-20..0 dB` attenuation on opposite channel) + anti-clipping protection.
  - Parallel effects: `Virtualizer` (`0..1000`, `VIRTUALIZATION_MODE_BINAURAL`, guarded on `sessionId == 0 && SDK_INT >= 34`) and `PresetReverb` (`0..5`: None, Small Room, Medium Room, Large Room, Medium Hall, Large Hall).
- Legacy Fallback (API < 28 or manual Legacy toggle): `Equalizer`, `BassBoost`, `LoudnessEnhancer`, `Virtualizer`, `PresetReverb`.
- **Hybrid Session & Per-Device Auto-Apply:**
  - Listen to `OPEN_AUDIO_EFFECT_CONTROL_SESSION` / `CLOSE_AUDIO_EFFECT_CONTROL_SESSION` via `SessionReceiver`, fallback to Global Mix (`sessionId = 0`), plus user toggle to force Global Mode.
  - Monitor audio output route via `AudioManager.registerAudioDeviceCallback` to detect `Speaker`, `Wired Headphones / USB`, and individual `Bluetooth` devices (using `AudioDeviceInfo.productName`) and automatically save/apply the linked profile.
  - Persistent `ForegroundService` (`foregroundServiceType="mediaPlayback"`) keeps effects active with screen off and provides Stop/Status notification.

## 3. Modern Jetpack Compose Material 3 + AGSL UI
- Dark Studio Material 3 theme matching MPSound Pro desktop.
- Real-time interactive EQ Frequency Response Curve drawn directly over vertical band faders.
- Animated glowing wave ambient background using **AGSL `RuntimeShader`** (`android.graphics.RuntimeShader` + `ShaderBrush`) on Android 13+ (`SDK_INT >= 33`), with automatic smooth **Compose `Canvas`** wave fallback on Android 9–12 (`SDK_INT < 33`).
- Syncs all 24 built-in presets directly from `shared/presets.json` (bundled into `assets/presets.json`), supports saving/deleting custom presets locally in JSON storage, and Backup/Restore via SAF.
