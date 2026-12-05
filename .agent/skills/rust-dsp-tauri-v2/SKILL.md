---
name: rust-dsp-tauri-v2
description: Standards for building the MPSound Windows desktop backend using Tauri v2, lock-free real-time Rust DSP, cpal WASAPI pass-through, and symphonia playback.
---

# Rust DSP & Tauri v2 Skill

## 1. Pure Tauri v2 Architecture
- Use Tauri v2 exclusively:
  - Rust: `tauri = { version = "2", features = [...] }`, `tauri-build = "2"`, `tauri-plugin-dialog = "2"`, `tauri-plugin-fs = "2"` (only what is actually needed).
  - Frontend: `@tauri-apps/api` v2 (`@tauri-apps/api/core` `invoke`, `@tauri-apps/api/event` `listen`, `@tauri-apps/api/window`).
  - Permissions: define explicit ACLs in `windows/src-tauri/capabilities/default.json`.
  - **NEVER** use Tauri v1 keys (`tauri.allowlist`, `package.productName` inside old v1 schema, `@tauri-apps/api/tauri`).

## 2. Independent Pure-Rust DSP Crate (`windows/crates/mpsound-dsp`)
- Keep all DSP mathematics OS-independent in `windows/crates/mpsound-dsp` so `cargo test` runs natively on both Linux and Windows.
- **Real-Time Audio Thread Safety:**
  - Inside `process_frame` / `process_block` on the audio callback thread: **ZERO** heap allocations (`Vec::new`, `String`, `Box::new`, `format!`) and **ZERO** blocking `Mutex::lock()` calls.
  - Use lock-free atomics (`AtomicU32` storing `f32::to_bits`, `AtomicBool`, `AtomicU64`) or triple-buffered/ring-buffer parameter passing, paired with per-sample exponential smoothing (`current += coeff * (target - current)`) to eliminate zipper noise / clicks when sliders move.

## 3. Mathematically Verified DSP Chain
Implement the full real-time stereo pipeline in `f32` audio samples with `f64` biquad coefficient calculation (RBJ Audio EQ Cookbook, Direct Form II Transposed):
1. **Bypass Guard:** Smooth dry/wet crossfade or instant clean bypass when disabled.
2. **Pre-EQ Low-Shelf Bass Boost:** Cutoff `10.0..=150.0 Hz` (default `80 Hz`), Q `0.707`, Gain `0.0..=+15.0 dB` (configurable max up to `+30 dB`).
3. **10-Band Peaking EQ:** ISO center frequencies `[31.25, 62.5, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0] Hz`, per-band Gain `-15.0..=+15.0 dB`, per-band Q-Factor `0.4..=6.0` (default `1.414`).
4. **Auto-Gain Compensation:** Computes net energy/RMS loudness shift across active EQ + Bass Boost bands and applies smooth compensating attenuation so boosting bands doesn't artificially fool loudness perception or overload the limiter.
5. **Stereo Width & Crossfeed:** Mid-Side (`M = 0.5*(L+R)`, `S = 0.5*(L-R)`) stereo width scaling (`0.0..=2.0`) plus optional subtle low-passed headphone crossfeed.
6. **Loudness Gain & L/R Channel Balance:** Loudness makeup gain (`0.0..=+20.0 dB`) combined with smooth stereo balance (`pan ∈ [-1.0, +1.0]`, attenuating opposite channel up to `-20 dB`).
7. **True-Peak Lookahead + Soft Limiter:** Short lookahead delay line (fixed pre-allocated ring buffer, e.g., 2–5 ms) with peak envelope follower + `tanh` soft-saturation safety ceiling ensuring output never exceeds `<= 0.0 dBFS` (`|sample| <= 0.999` / `1.0`) and never emits `NaN` or `Inf`.
8. **64-Bin FFT Spectrum Analyzer:** Pre-allocated `rustfft` planner (1024 or 2048-point Hann-windowed FFT) writing logarithmically spaced 64-bin normalized magnitudes (`0.0..=1.0`) into lock-free atomic slots for the frontend visualizer.
9. **Equalizer APO Export:** Deterministic generator producing valid Equalizer APO `config.txt` (`Preamp`, `Filter ON LS`, `Filter ON PK`, `Copy:` balance/width comments).

## 4. Audio I/O & Playback (`windows/src-tauri`)
- **Live Pass-through (`cpal`):** Selectable Input (e.g., VB-Cable / Virtual Cable / Mic) and Output devices, running DSP in real time; isolate any Windows-only WASAPI helpers with `#[cfg(target_os = "windows")]` so `cargo check` passes cleanly on Linux.
- **Built-in High-Res Player (`symphonia`):** Real decoding of MP3, WAV, FLAC, and OGG into a lock-free ring buffer feeding the exact same `mpsound-dsp` engine, supporting playlist, play/pause, next/prev, and seek.
