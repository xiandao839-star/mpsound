---
name: threejs-audio-studio-ui
description: Design and performance rules for the MPSound Dark Cyber-Studio frontend built with Vite, TypeScript, and Three.js.
---

# Three.js Audio Studio UI Skill

## 1. Visual Aesthetic — Dark Cyber-Studio
- Palette: Deep obsidian studio background (`#07090F` / `#0C101A`), refined translucent glass panels (`rgba(16, 22, 36, 0.72)` with `backdrop-filter: blur(16px)` and crisp `1px solid rgba(148, 163, 184, 0.14)` hairline borders), restrained cyan/teal (`#22D3EE`) and electric violet (`#818CF8`) accents, high-contrast typography (`#F1F5F9` primary, `#94A3B8` muted), tabular numerals (`font-variant-numeric: tabular-nums`) for all dB/Hz/Q readouts.
- Avoid visual clutter, garish neon glare, or unreadable low-contrast text.

## 2. Live Three.js 3D Audio Spectrum + Real-Time Frequency Response Curve
- **Three.js 3D Visualizer:**
  - Renders a 3D 64-bar audio spectrum arc/wave plus a reactive glowing energy ring and subtle particle/horizon grid driven directly by the **live 64-bin FFT magnitudes** streamed from the Rust backend (gracefully idling to a calm subtle floor when audio is paused/silent, never fabricating fake music spikes).
  - Smooth temporal interpolation (fast attack, smooth decay) on the 64 bins so visuals feel fluid at 60 FPS.
- **Interactive Frequency Response Curve:**
  - Computes the exact combined magnitude response `H(f)` in dB (`20 Hz .. 20 kHz` log frequency axis) from the current 10-band Peaking EQ (Gain + Q) and Low-Shelf Bass Boost parameters, redrawing in real time as sliders or Q-factors change.

## 3. Mandatory GPU & Power Optimization
- **Automatic Visibility Pause:** Listen to `document.addEventListener('visibilitychange', ...)`. Whenever `document.visibilityState === 'hidden'`, immediately cancel `requestAnimationFrame` and pause WebGL rendering; resume cleanly when visible (unless Eco Mode is active).
- **Eco Mode Toggle:** Provide a prominent **Eco Mode** button in the top header. When enabled:
  - Stops the `requestAnimationFrame` loop completely, hides/suspends the WebGL canvas, and drops GPU usage to near zero (ideal when gaming or running on battery), while keeping the lightweight 2D EQ curve and all audio controls fully responsive.
- **Proper WebGL Cleanup:** Cap `renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2))`, handle `ResizeObserver` cleanly, and dispose geometries/materials on teardown.
