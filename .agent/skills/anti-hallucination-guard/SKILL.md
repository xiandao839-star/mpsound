---
name: anti-hallucination-guard
description: Strict verification and anti-hallucination rules preventing stubs, TODOs, fabricated APIs, or uncompiled code across Rust, TypeScript, and Android Kotlin.
---

# Anti-Hallucination Guard Skill

Follow these rules strictly across every phase of development:

## 1. Zero Placeholders & Zero Fake Implementations
- **FORBIDDEN:** `// TODO`, `FIXME`, `unimplemented!()`, `todo!()`, `throw NotImplementedError()`, mock/hardcoded fake FFT arrays for the primary audio pipeline, or stubbed audio DSP functions.
- Every UI control exposed to the user must wire directly to real state and real backend/audio parameters.
- Every preset, frequency band, and filter formula must match the mathematical and schema definitions in `shared/presets.json` and `docs/apk_audit_and_arch.md`.

## 2. Dependency & API Accuracy
- Use only real, published, mutually compatible dependency versions in `Cargo.toml`, `package.json`, and `build.gradle.kts`.
- Never invent Android SDK, Tauri, Rust crate, or Three.js methods/enums. Verify exact signatures against installed toolchains or crate/SDK documentation.
- Align Android `compileSdk` / `targetSdk` with the SDK platforms actually installed on the build host and CI runner.

## 3. Mandatory Verify Gates (Sequential Progression)
- Never advance to the next phase until the current phase's Verify Gate passes with exit code `0`:
  - **Android Gate:** `./gradlew assembleDebug` builds a valid APK and `aapt2 dump permissions` confirms **0** `INTERNET` or ad/tracking permissions.
  - **Rust DSP Gate:** `cargo test` passes 100% on `mpsound-dsp` (validating frequency response gain, finite outputs with no `NaN`/`Inf`, limiter ceiling ≤ 0 dBFS, and Equalizer APO export formatting).
  - **Frontend Gate:** `npm install && npm run build` succeeds with strict TypeScript checking and zero Vite bundling errors.
  - **Tauri Backend Gate:** `cargo check` passes cleanly without compilation errors.
- Whenever a Verify Gate fails, inspect the exact compiler/test log, fix the root cause completely, and re-run the gate until it passes.
