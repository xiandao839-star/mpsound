# MPSound Pro — Engineering Guidelines & Agent Rules

This repository hosts **MPSound Pro**, a clean, offline-first, high-precision audio equalizer and DSP studio for **Android** (`android/`) and **Windows PC** (`windows/`), sharing a unified 24-preset definition in `shared/presets.json`.

## Mandatory Agent Skills

All agents working in this repository **MUST** follow the rules defined in the project skills under `.agent/skills/`:

1. [`.agent/skills/anti-hallucination-guard/SKILL.md`](.agent/skills/anti-hallucination-guard/SKILL.md) — Strict prohibition against stubs, placeholders, `TODO`s, fake audio loops, or unverified dependencies. Every phase must pass real compiler/test Verify Gates.
2. [`.agent/skills/rust-dsp-tauri-v2/SKILL.md`](.agent/skills/rust-dsp-tauri-v2/SKILL.md) — Tauri v2 architecture (`tauri = "2"`, `capabilities/default.json`), real-time lock-free audio thread safety, and mathematically verified RBJ Biquad + Limiter + FFT DSP in `windows/crates/mpsound-dsp`.
3. [`.agent/skills/threejs-audio-studio-ui/SKILL.md`](.agent/skills/threejs-audio-studio-ui/SKILL.md) — Dark Cyber-Studio glassmorphism UI, Three.js 3D spectrum driven by live 64-bin Rust FFT, real-time EQ frequency response curve, visibility pause, and Eco Mode GPU bypass.
4. [`.agent/skills/android-audiofx-compose/SKILL.md`](.agent/skills/android-audiofx-compose/SKILL.md) — 100% offline Android app (zero `INTERNET`/ad/tracking permissions), `DynamicsProcessing` (Pre-EQ, 3-mode MBC, 5/10-band Post-EQ, 2-channel Limiter/Balance) + `Virtualizer` + `PresetReverb`, Hybrid Audio Session, per-device auto-apply, Jetpack Compose Material 3 + AGSL RuntimeShader with Canvas fallback.

## Repository Layout

- `shared/presets.json` — Single source of truth for all 24 built-in presets (10-band & 5-band).
- `android/` — Offline Kotlin + Jetpack Compose + AudioFX Android application.
- `windows/crates/mpsound-dsp/` — OS-independent pure Rust real-time DSP engine & unit tests.
- `windows/src-tauri/` — Tauri v2 desktop backend (`cpal` live pass-through + `symphonia` audio player + FFT stream + Equalizer APO export).
- `windows/ui/` — Vite + TypeScript + Three.js Dark Cyber-Studio frontend.
- `docs/apk_audit_and_arch.md` — Reference static audit & architecture specification.
- `.github/workflows/` — Independent CI pipelines for Android APK and Windows Tauri bundles.

## Verification Gates

No change is considered complete until the corresponding build/test gate passes cleanly:
- **Android:** `cd android && ./gradlew assembleDebug` + verify merged `AndroidManifest.xml` has zero `INTERNET` permissions.
- **Rust DSP:** `cd windows && cargo test -p mpsound-dsp` (100% pass).
- **Windows Frontend:** `cd windows/ui && npm install && npm run build` (0 TS/Vite errors).
- **Tauri Backend:** `cd windows/src-tauri && cargo check` (0 Rust compiler errors).
