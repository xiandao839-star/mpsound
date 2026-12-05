import "./style.css";
import {
  deleteCustomPreset,
  exportApoConfig,
  getAudioDevices,
  getInitialState,
  getPlaybackStatus,
  pickApoSavePath,
  pickAudioFiles,
  playerLoadAndPlay,
  playerSeek,
  playerTogglePause,
  saveCustomPreset,
  startLivePassthrough,
  stopAudioMode,
  subscribeSpectrum,
  updateDspParams,
} from "./api";
import { drawEqResponseCurve } from "./eqCurve";
import {
  defaultDspParams,
  ISO_BAND_LABELS,
  type AudioDeviceList,
  type DesktopPreset,
  type DspParams,
  type PlaybackStatus,
  type PlaylistItem,
  type SpectrumFrame,
} from "./types";
import { StudioVisualizer3D } from "./visualizer3d";

let params: DspParams = defaultDspParams();
let presets: DesktopPreset[] = [];
let activePresetId = "flat";
let devices: AudioDeviceList = {
  inputs: [],
  outputs: [],
  defaultInput: null,
  defaultOutput: null,
  hostName: "",
};
let playback: PlaybackStatus = {
  mode: "idle",
  isPlaying: false,
  trackPath: null,
  trackTitle: null,
  positionSecs: 0,
  durationSecs: 0,
  sampleRate: 48000,
  inputDevice: null,
  outputDevice: null,
  lastError: null,
};

let playlist: PlaylistItem[] = [];
let currentTrackIndex = -1;
let sourceTab: "player" | "live" = "player";
let ecoMode = false;
let visualizer: StudioVisualizer3D | null = null;
let isSeeking = false;

function formatTime(secs: number): string {
  const s = Math.max(0, Math.floor(secs));
  const m = Math.floor(s / 60);
  const rem = s % 60;
  return `${String(m).padStart(2, "0")}:${String(rem).padStart(2, "0")}`;
}

function setToast(msg: string, isError = false): void {
  const el = document.getElementById("toast-bar");
  if (!el) return;
  el.textContent = msg;
  el.style.color = isError ? "#FB7185" : "#22D3EE";
}

function renderShell(): void {
  const root = document.getElementById("app");
  if (!root) return;

  root.innerHTML = `
    <div class="studio-shell">
      <header class="glass-panel studio-header">
        <div class="brand">
          <div class="brand-mark"><span></span><span></span><span></span><span></span></div>
          <div>
            <h1>MPSound Pro</h1>
            <div class="brand-sub">Real-Time Rust DSP Studio • RBJ Biquad + True-Peak Limiter</div>
          </div>
        </div>

        <div class="header-controls">
          <div class="meters-strip tabular">
            <div class="meter-bar-group">
              <div class="meter-track"><div id="meter-l" class="meter-fill"></div></div>
              <div class="meter-track"><div id="meter-r" class="meter-fill"></div></div>
            </div>
            <span class="meter-stat">GR <strong id="meter-gr">0.0 dB</strong></span>
            <span class="meter-stat">Auto <strong id="meter-auto">0.0 dB</strong></span>
          </div>
          <button id="btn-bypass" class="btn">Bypass: OFF</button>
          <button id="btn-eco" class="btn">Eco Mode: OFF</button>
          <button id="btn-export-apo" class="btn btn-primary">Export APO config.txt</button>
        </div>
      </header>

      <section class="visual-grid">
        <div class="glass-panel visual-card">
          <div class="visual-card-header">
            <span class="card-title">3D FFT Spectrum (Live 64-Bin)</span>
            <span id="viz-status" class="brand-sub tabular">60 FPS WebGL</span>
          </div>
          <div id="visualizer-stage" class="visualizer-stage">
            <div id="eco-placeholder" class="eco-placeholder">
              <strong>Eco Mode Active — WebGL GPU Suspended</strong>
              <span>Audio DSP continues running at full precision with near-zero GPU usage.</span>
            </div>
          </div>
        </div>

        <div class="glass-panel visual-card">
          <div class="visual-card-header">
            <span class="card-title">EQ Frequency Response Curve</span>
            <span class="brand-sub tabular">20 Hz – 20 kHz • ±18 dB</span>
          </div>
          <canvas id="eq-curve-canvas" class="eq-curve-canvas"></canvas>
        </div>
      </section>

      <section class="glass-panel presets-bar">
        <div class="presets-top">
          <span class="card-title" id="presets-count-title">Presets</span>
          <div class="header-controls">
            <input id="input-preset-name" class="studio-input" placeholder="Custom preset name..." />
            <button id="btn-save-preset" class="btn btn-primary">Save Preset</button>
            <button id="btn-reset-flat" class="btn">Reset Flat</button>
          </div>
        </div>
        <div id="preset-strip" class="preset-strip"></div>
      </section>

      <section class="glass-panel">
        <div class="eq-deck-header">
          <span class="card-title">10-Band Parametric / Graphic Equalizer (Gain ±15 dB &amp; Q-Factor)</span>
          <label class="toggle-label">
            <input id="chk-eq-enabled" type="checkbox" checked />
            <span>EQ Active</span>
          </label>
        </div>
        <div id="eq-bands-grid" class="eq-bands-grid"></div>
      </section>

      <section class="fx-grid">
        <div class="glass-panel fx-card">
          <div class="fx-row">
            <span class="card-title">Pre-EQ Bass Boost</span>
            <label class="toggle-label">
              <input id="chk-bass" type="checkbox" />
              <span>Enable</span>
            </label>
          </div>
          <div class="slider-field">
            <div class="slider-field-head">
              <span>Low-Shelf Gain</span>
              <strong id="val-bass-gain" class="tabular">+4.0 dB</strong>
            </div>
            <input id="rng-bass-gain" class="studio-slider" type="range" min="0" max="15" step="0.5" value="4" />
          </div>
          <div class="slider-field">
            <div class="slider-field-head">
              <span>Cutoff Frequency</span>
              <strong id="val-bass-freq" class="tabular">80 Hz</strong>
            </div>
            <input id="rng-bass-freq" class="studio-slider" type="range" min="10" max="150" step="5" value="80" />
          </div>
        </div>

        <div class="glass-panel fx-card">
          <div class="fx-row">
            <span class="card-title">Loudness &amp; True-Peak Limiter</span>
            <label class="toggle-label">
              <input id="chk-autogain" type="checkbox" checked />
              <span>Auto-Gain</span>
            </label>
          </div>
          <div class="slider-field">
            <div class="slider-field-head">
              <label class="toggle-label">
                <input id="chk-loudness" type="checkbox" />
                <span>Loudness Boost</span>
              </label>
              <strong id="val-loudness" class="tabular">+0.0 dB</strong>
            </div>
            <input id="rng-loudness" class="studio-slider" type="range" min="0" max="20" step="0.5" value="0" />
          </div>
          <div class="slider-field">
            <div class="slider-field-head">
              <label class="toggle-label">
                <input id="chk-limiter" type="checkbox" checked />
                <span>Limiter Ceiling</span>
              </label>
              <strong id="val-ceiling" class="tabular">-0.3 dBFS</strong>
            </div>
            <input id="rng-ceiling" class="studio-slider" type="range" min="-6" max="-0.1" step="0.1" value="-0.3" />
          </div>
        </div>

        <div class="glass-panel fx-card">
          <div class="fx-row">
            <span class="card-title">Stereo Stage &amp; Balance</span>
            <label class="toggle-label">
              <input id="chk-crossfeed" type="checkbox" />
              <span>Crossfeed</span>
            </label>
          </div>
          <div class="slider-field">
            <div class="slider-field-head">
              <span>Stereo Width (M/S)</span>
              <strong id="val-width" class="tabular">100%</strong>
            </div>
            <input id="rng-width" class="studio-slider" type="range" min="0" max="2" step="0.05" value="1" />
          </div>
          <div class="slider-field">
            <div class="slider-field-head">
              <span>Channel Balance (L / R)</span>
              <div>
                <strong id="val-balance" class="tabular">Center</strong>
                <button id="btn-center-bal" class="btn" style="padding: 1px 6px; margin-left: 4px; font-size: 10px;">0</button>
              </div>
            </div>
            <input id="rng-balance" class="studio-slider" type="range" min="-1" max="1" step="0.05" value="0" />
          </div>
        </div>
      </section>

      <section class="glass-panel">
        <div class="source-header">
          <div class="mode-tabs">
            <button id="tab-player" class="mode-tab active">Music Player (FLAC / MP3 / WAV / OGG)</button>
            <button id="tab-live" class="mode-tab">Live WASAPI Pass-Through (VB-Cable / Mic)</button>
          </div>
          <div id="audio-status-pill" class="brand-sub tabular">Idle</div>
        </div>

        <div id="panel-player" class="source-panel active">
          <div class="player-transport">
            <button id="btn-add-tracks" class="btn btn-primary">+ Open Audio Files</button>
            <button id="btn-prev" class="btn">Prev</button>
            <button id="btn-play-pause" class="btn btn-primary">Play / Pause</button>
            <button id="btn-next" class="btn">Next</button>
            <button id="btn-stop-player" class="btn">Stop</button>
            <select id="sel-player-output" class="studio-select" style="margin-left: auto; min-width: 220px;"></select>
          </div>
          <div class="seek-row tabular">
            <span id="time-cur">00:00</span>
            <input id="rng-seek" class="studio-slider" type="range" min="0" max="100" step="0.2" value="0" />
            <span id="time-dur">00:00</span>
          </div>
          <div id="playlist-box" class="playlist-box">
            <div class="brand-sub" style="padding: 6px;">No tracks loaded. Click "+ Open Audio Files" to add MP3, WAV, FLAC, or OGG files.</div>
          </div>
        </div>

        <div id="panel-live" class="source-panel">
          <div class="device-grid">
            <label class="select-field">
              <span>Input Device (e.g. CABLE Output / Virtual Mic)</span>
              <select id="sel-live-input" class="studio-select"></select>
            </label>
            <label class="select-field">
              <span>Output Device (Headphones / DAC / Speakers)</span>
              <select id="sel-live-output" class="studio-select"></select>
            </label>
            <div class="header-controls">
              <button id="btn-refresh-dev" class="btn">Refresh</button>
              <button id="btn-start-live" class="btn btn-primary">Start Live DSP</button>
              <button id="btn-stop-live" class="btn">Stop</button>
            </div>
          </div>
        </div>

        <div id="toast-bar" class="toast-bar" style="margin-top: 8px;"></div>
      </section>
    </div>
  `;
}

function buildEqBandsDom(): void {
  const grid = document.getElementById("eq-bands-grid");
  if (!grid) return;
  grid.innerHTML = "";

  ISO_BAND_LABELS.forEach((label, idx) => {
    const col = document.createElement("div");
    col.className = "eq-band-col";
    col.innerHTML = `
      <span id="band-gain-val-${idx}" class="band-gain-readout tabular">+0.0 dB</span>
      <div class="vertical-slider-wrap">
        <input id="band-gain-${idx}" class="eq-gain-slider" type="range" min="-15" max="15" step="0.5" value="0" title="Double-click to reset 0 dB" />
      </div>
      <span class="band-freq-label">${label}</span>
      <div class="band-q-wrap">
        <span id="band-q-val-${idx}" class="band-q-label tabular">Q 1.41</span>
        <input id="band-q-${idx}" class="q-slider" type="range" min="0.4" max="6.0" step="0.05" value="1.414" />
      </div>
    `;
    grid.appendChild(col);

    const gainSlider = col.querySelector<HTMLInputElement>(`#band-gain-${idx}`)!;
    const qSlider = col.querySelector<HTMLInputElement>(`#band-q-${idx}`)!;

    gainSlider.addEventListener("input", () => {
      params.bandGainsDb[idx] = parseFloat(gainSlider.value);
      activePresetId = "custom";
      syncControlsFromParams();
      pushParams();
    });
    gainSlider.addEventListener("dblclick", () => {
      params.bandGainsDb[idx] = 0;
      activePresetId = "custom";
      syncControlsFromParams();
      pushParams();
    });
    qSlider.addEventListener("input", () => {
      params.bandQ[idx] = parseFloat(qSlider.value);
      syncControlsFromParams();
      pushParams();
    });
  });
}

function renderPresetStrip(): void {
  const strip = document.getElementById("preset-strip");
  const title = document.getElementById("presets-count-title");
  if (!strip) return;
  if (title) title.textContent = `Presets (${presets.length} Synced)`;
  strip.innerHTML = "";

  presets.forEach((p) => {
    const chip = document.createElement("button");
    chip.type = "button";
    chip.className = `preset-chip ${p.category} ${p.id === activePresetId ? "active" : ""}`;
    chip.textContent = p.name;
    chip.addEventListener("click", () => applyPreset(p));

    if (p.isCustom) {
      const del = document.createElement("span");
      del.className = "preset-del";
      del.textContent = "×";
      del.title = "Delete custom preset";
      del.addEventListener("click", async (ev) => {
        ev.stopPropagation();
        try {
          presets = await deleteCustomPreset(p.id);
          if (activePresetId === p.id) activePresetId = "custom";
          renderPresetStrip();
          setToast(`Deleted custom preset "${p.name}".`);
        } catch (err) {
          setToast(String(err), true);
        }
      });
      chip.appendChild(del);
    }
    strip.appendChild(chip);
  });
}

function applyPreset(preset: DesktopPreset): void {
  activePresetId = preset.id;
  if (preset.fullParams) {
    params = {
      ...preset.fullParams,
      bandGainsDb: [...preset.fullParams.bandGainsDb],
      bandQ: [...preset.fullParams.bandQ],
    };
  } else {
    params.bandGainsDb = [...preset.gains10Db];
  }
  syncControlsFromParams();
  renderPresetStrip();
  pushParams();
}

function syncControlsFromParams(): void {
  const setVal = (id: string, v: string) => {
    const el = document.getElementById(id) as HTMLInputElement | null;
    if (el) el.value = v;
  };
  const setChk = (id: string, checked: boolean) => {
    const el = document.getElementById(id) as HTMLInputElement | null;
    if (el) el.checked = checked;
  };
  const setText = (id: string, text: string) => {
    const el = document.getElementById(id);
    if (el) el.textContent = text;
  };

  const bypassBtn = document.getElementById("btn-bypass");
  if (bypassBtn) {
    bypassBtn.textContent = params.bypass ? "Bypass: ON" : "Bypass: OFF";
    bypassBtn.className = params.bypass ? "btn btn-active-rose" : "btn";
  }

  setChk("chk-eq-enabled", params.eqEnabled);
  for (let i = 0; i < 10; i++) {
    const g = params.bandGainsDb[i] ?? 0;
    const q = params.bandQ[i] ?? 1.414;
    setVal(`band-gain-${i}`, String(g));
    setText(`band-gain-val-${i}`, `${g >= 0 ? "+" : ""}${g.toFixed(1)} dB`);
    setVal(`band-q-${i}`, String(q));
    setText(`band-q-val-${i}`, `Q ${q.toFixed(2)}`);
  }

  setChk("chk-bass", params.bassBoostEnabled);
  setVal("rng-bass-gain", String(params.bassBoostGainDb));
  setText("val-bass-gain", `+${params.bassBoostGainDb.toFixed(1)} dB`);
  setVal("rng-bass-freq", String(params.bassBoostFreqHz));
  setText("val-bass-freq", `${Math.round(params.bassBoostFreqHz)} Hz`);

  setChk("chk-autogain", params.autoGainEnabled);
  setChk("chk-loudness", params.loudnessEnabled);
  setVal("rng-loudness", String(params.loudnessGainDb));
  setText("val-loudness", `+${params.loudnessGainDb.toFixed(1)} dB`);
  setChk("chk-limiter", params.limiterEnabled);
  setVal("rng-ceiling", String(params.limiterCeilingDb));
  setText("val-ceiling", `${params.limiterCeilingDb.toFixed(1)} dBFS`);

  setChk("chk-crossfeed", params.crossfeedEnabled);
  setVal("rng-width", String(params.stereoWidth));
  setText("val-width", `${Math.round(params.stereoWidth * 100)}%`);
  setVal("rng-balance", String(params.channelBalance));
  if (Math.abs(params.channelBalance) < 0.02) {
    setText("val-balance", "Center");
  } else if (params.channelBalance < 0) {
    setText("val-balance", `L ${Math.round(Math.abs(params.channelBalance) * 100)}%`);
  } else {
    setText("val-balance", `R ${Math.round(params.channelBalance * 100)}%`);
  }

  const curveCanvas = document.getElementById("eq-curve-canvas") as HTMLCanvasElement | null;
  if (curveCanvas) {
    drawEqResponseCurve(curveCanvas, params, playback.sampleRate || 48000);
  }
}

let pushTimer: number | null = null;
function pushParams(): void {
  if (pushTimer !== null) window.clearTimeout(pushTimer);
  pushTimer = window.setTimeout(() => {
    pushTimer = null;
    updateDspParams(params).catch((err) => setToast(String(err), true));
  }, 16);
}

function renderDevices(): void {
  const fillSelect = (id: string, list: string[], defVal: string | null) => {
    const sel = document.getElementById(id) as HTMLSelectElement | null;
    if (!sel) return;
    const prev = sel.value;
    sel.innerHTML = "";
    if (list.length === 0) {
      const opt = document.createElement("option");
      opt.value = "";
      opt.textContent = "System Default";
      sel.appendChild(opt);
      return;
    }
    list.forEach((name) => {
      const opt = document.createElement("option");
      opt.value = name;
      opt.textContent = name === defVal ? `${name} (Default)` : name;
      sel.appendChild(opt);
    });
    if (prev && list.includes(prev)) {
      sel.value = prev;
    } else if (defVal && list.includes(defVal)) {
      sel.value = defVal;
    }
  };

  fillSelect("sel-live-input", devices.inputs, devices.defaultInput);
  fillSelect("sel-live-output", devices.outputs, devices.defaultOutput);
  fillSelect("sel-player-output", devices.outputs, devices.defaultOutput);
}

function renderPlaylist(): void {
  const box = document.getElementById("playlist-box");
  if (!box) return;
  if (playlist.length === 0) {
    box.innerHTML = `<div class="brand-sub" style="padding: 6px;">No tracks loaded. Click "+ Open Audio Files" to add MP3, WAV, FLAC, or OGG files.</div>`;
    return;
  }
  box.innerHTML = "";
  playlist.forEach((item, idx) => {
    const row = document.createElement("div");
    row.className = `playlist-item ${idx === currentTrackIndex ? "active" : ""}`;
    row.innerHTML = `<span>${idx + 1}. ${item.title}</span><span>${idx === currentTrackIndex && playback.isPlaying ? "Playing" : ""}</span>`;
    row.addEventListener("click", () => playTrackAt(idx));
    box.appendChild(row);
  });
}

async function playTrackAt(idx: number): Promise<void> {
  if (idx < 0 || idx >= playlist.length) return;
  currentTrackIndex = idx;
  const outSel = document.getElementById("sel-player-output") as HTMLSelectElement | null;
  const outputName = outSel?.value || null;
  try {
    playback = await playerLoadAndPlay(playlist[idx].path, outputName);
    renderPlaybackUi();
    renderPlaylist();
    setToast(`Playing: ${playlist[idx].title}`);
  } catch (err) {
    setToast(String(err), true);
  }
}

function renderPlaybackUi(): void {
  const pill = document.getElementById("audio-status-pill");
  if (pill) {
    if (playback.mode === "live") {
      pill.textContent = `LIVE WASAPI • ${playback.sampleRate} Hz • ${playback.inputDevice ?? "Input"} → ${playback.outputDevice ?? "Output"}`;
    } else if (playback.mode === "player") {
      pill.textContent = `${playback.isPlaying ? "PLAYING" : "PAUSED"} • ${playback.sampleRate} Hz • ${playback.trackTitle ?? ""}`;
    } else {
      pill.textContent = `Idle • Host: ${devices.hostName || "Audio"}`;
    }
  }

  const timeCur = document.getElementById("time-cur");
  const timeDur = document.getElementById("time-dur");
  const seek = document.getElementById("rng-seek") as HTMLInputElement | null;
  if (timeCur) timeCur.textContent = formatTime(playback.positionSecs);
  if (timeDur) timeDur.textContent = formatTime(playback.durationSecs);
  if (seek && !isSeeking) {
    seek.max = String(Math.max(1, playback.durationSecs));
    seek.value = String(Math.min(playback.positionSecs, Math.max(1, playback.durationSecs)));
  }

  const playBtn = document.getElementById("btn-play-pause");
  if (playBtn) {
    playBtn.textContent = playback.mode === "player" && playback.isPlaying ? "Pause" : "Play";
  }
}

function handleSpectrumFrame(frame: SpectrumFrame): void {
  if (visualizer && !ecoMode) {
    visualizer.updateSpectrum(frame.bins);
  }
  const ml = document.getElementById("meter-l");
  const mr = document.getElementById("meter-r");
  const gr = document.getElementById("meter-gr");
  const auto = document.getElementById("meter-auto");

  if (ml) ml.style.width = `${Math.min(100, Math.round(frame.peakLeft * 100))}%`;
  if (mr) mr.style.width = `${Math.min(100, Math.round(frame.peakRight * 100))}%`;
  if (gr) gr.textContent = `${frame.limiterGrDb.toFixed(1)} dB`;
  if (auto) auto.textContent = `${frame.autoGainDb.toFixed(1)} dB`;
}

function wireEvents(): void {
  document.getElementById("btn-bypass")?.addEventListener("click", () => {
    params.bypass = !params.bypass;
    syncControlsFromParams();
    pushParams();
  });

  document.getElementById("btn-eco")?.addEventListener("click", () => {
    ecoMode = !ecoMode;
    visualizer?.setEcoMode(ecoMode);
    const btn = document.getElementById("btn-eco");
    const ph = document.getElementById("eco-placeholder");
    const status = document.getElementById("viz-status");
    if (btn) {
      btn.textContent = ecoMode ? "Eco Mode: ON (GPU Off)" : "Eco Mode: OFF";
      btn.className = ecoMode ? "btn btn-active-emerald" : "btn";
    }
    ph?.classList.toggle("visible", ecoMode);
    if (status) status.textContent = ecoMode ? "GPU Suspended" : "60 FPS WebGL";
  });

  document.getElementById("btn-export-apo")?.addEventListener("click", async () => {
    try {
      const savePath = await pickApoSavePath();
      const txt = await exportApoConfig(params, savePath);
      if (savePath) {
        setToast(`Exported Equalizer APO config to: ${savePath}`);
      } else {
        await navigator.clipboard?.writeText(txt).catch(() => {});
        setToast("Equalizer APO config.txt generated & copied to clipboard.");
      }
    } catch (err) {
      setToast(String(err), true);
    }
  });

  document.getElementById("btn-save-preset")?.addEventListener("click", async () => {
    const input = document.getElementById("input-preset-name") as HTMLInputElement | null;
    const name = input?.value.trim() || "Custom Studio";
    try {
      presets = await saveCustomPreset(name, params);
      const newest = presets[presets.length - 1];
      if (newest) activePresetId = newest.id;
      if (input) input.value = "";
      renderPresetStrip();
      setToast(`Saved custom preset "${name}".`);
    } catch (err) {
      setToast(String(err), true);
    }
  });

  document.getElementById("btn-reset-flat")?.addEventListener("click", () => {
    activePresetId = "flat";
    params.bandGainsDb = [0, 0, 0, 0, 0, 0, 0, 0, 0, 0];
    params.bandQ = [1.414, 1.414, 1.414, 1.414, 1.414, 1.414, 1.414, 1.414, 1.414, 1.414];
    syncControlsFromParams();
    renderPresetStrip();
    pushParams();
  });

  // Checkboxes & sliders
  document.getElementById("chk-eq-enabled")?.addEventListener("change", (e) => {
    params.eqEnabled = (e.target as HTMLInputElement).checked;
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("chk-bass")?.addEventListener("change", (e) => {
    params.bassBoostEnabled = (e.target as HTMLInputElement).checked;
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("rng-bass-gain")?.addEventListener("input", (e) => {
    params.bassBoostGainDb = parseFloat((e.target as HTMLInputElement).value);
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("rng-bass-freq")?.addEventListener("input", (e) => {
    params.bassBoostFreqHz = parseFloat((e.target as HTMLInputElement).value);
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("chk-autogain")?.addEventListener("change", (e) => {
    params.autoGainEnabled = (e.target as HTMLInputElement).checked;
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("chk-loudness")?.addEventListener("change", (e) => {
    params.loudnessEnabled = (e.target as HTMLInputElement).checked;
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("rng-loudness")?.addEventListener("input", (e) => {
    params.loudnessGainDb = parseFloat((e.target as HTMLInputElement).value);
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("chk-limiter")?.addEventListener("change", (e) => {
    params.limiterEnabled = (e.target as HTMLInputElement).checked;
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("rng-ceiling")?.addEventListener("input", (e) => {
    params.limiterCeilingDb = parseFloat((e.target as HTMLInputElement).value);
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("chk-crossfeed")?.addEventListener("change", (e) => {
    params.crossfeedEnabled = (e.target as HTMLInputElement).checked;
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("rng-width")?.addEventListener("input", (e) => {
    params.stereoWidth = parseFloat((e.target as HTMLInputElement).value);
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("rng-balance")?.addEventListener("input", (e) => {
    params.channelBalance = parseFloat((e.target as HTMLInputElement).value);
    syncControlsFromParams();
    pushParams();
  });
  document.getElementById("btn-center-bal")?.addEventListener("click", () => {
    params.channelBalance = 0;
    syncControlsFromParams();
    pushParams();
  });

  // Source tabs
  const switchTab = (tab: "player" | "live") => {
    sourceTab = tab;
    document.getElementById("tab-player")?.classList.toggle("active", sourceTab === "player");
    document.getElementById("tab-live")?.classList.toggle("active", sourceTab === "live");
    document.getElementById("panel-player")?.classList.toggle("active", sourceTab === "player");
    document.getElementById("panel-live")?.classList.toggle("active", sourceTab === "live");
  };
  document.getElementById("tab-player")?.addEventListener("click", () => switchTab("player"));
  document.getElementById("tab-live")?.addEventListener("click", () => switchTab("live"));

  // Player controls
  document.getElementById("btn-add-tracks")?.addEventListener("click", async () => {
    try {
      const paths = await pickAudioFiles();
      if (paths.length === 0) return;
      const wasEmpty = playlist.length === 0;
      paths.forEach((p) => {
        const title = p.split(/[\\/]/).pop() || p;
        playlist.push({ path: p, title });
      });
      renderPlaylist();
      if (wasEmpty) {
        await playTrackAt(0);
      }
    } catch (err) {
      setToast(String(err), true);
    }
  });

  document.getElementById("btn-play-pause")?.addEventListener("click", async () => {
    try {
      if (playback.mode !== "player") {
        if (playlist.length > 0) {
          await playTrackAt(currentTrackIndex >= 0 ? currentTrackIndex : 0);
        }
        return;
      }
      playback = await playerTogglePause();
      renderPlaybackUi();
      renderPlaylist();
    } catch (err) {
      setToast(String(err), true);
    }
  });

  document.getElementById("btn-prev")?.addEventListener("click", () => {
    if (playlist.length === 0) return;
    const prevIdx = currentTrackIndex <= 0 ? playlist.length - 1 : currentTrackIndex - 1;
    void playTrackAt(prevIdx);
  });

  document.getElementById("btn-next")?.addEventListener("click", () => {
    if (playlist.length === 0) return;
    const nextIdx = (currentTrackIndex + 1) % playlist.length;
    void playTrackAt(nextIdx);
  });

  document.getElementById("btn-stop-player")?.addEventListener("click", async () => {
    try {
      playback = await stopAudioMode();
      renderPlaybackUi();
      renderPlaylist();
    } catch (err) {
      setToast(String(err), true);
    }
  });

  const seekEl = document.getElementById("rng-seek") as HTMLInputElement | null;
  seekEl?.addEventListener("pointerdown", () => {
    isSeeking = true;
  });
  seekEl?.addEventListener("change", async () => {
    isSeeking = false;
    if (playback.mode === "player") {
      try {
        playback = await playerSeek(parseFloat(seekEl.value));
        renderPlaybackUi();
      } catch (err) {
        setToast(String(err), true);
      }
    }
  });

  // Live WASAPI controls
  document.getElementById("btn-refresh-dev")?.addEventListener("click", async () => {
    devices = await getAudioDevices();
    renderDevices();
    setToast(`Detected ${devices.inputs.length} inputs, ${devices.outputs.length} outputs.`);
  });

  document.getElementById("btn-start-live")?.addEventListener("click", async () => {
    const inSel = document.getElementById("sel-live-input") as HTMLSelectElement | null;
    const outSel = document.getElementById("sel-live-output") as HTMLSelectElement | null;
    try {
      playback = await startLivePassthrough(inSel?.value || null, outSel?.value || null);
      renderPlaybackUi();
      setToast("Live WASAPI DSP pass-through active.");
    } catch (err) {
      setToast(String(err), true);
    }
  });

  document.getElementById("btn-stop-live")?.addEventListener("click", async () => {
    try {
      playback = await stopAudioMode();
      renderPlaybackUi();
      setToast("Stopped live audio pass-through.");
    } catch (err) {
      setToast(String(err), true);
    }
  });

  window.addEventListener("resize", () => {
    const curveCanvas = document.getElementById("eq-curve-canvas") as HTMLCanvasElement | null;
    if (curveCanvas) drawEqResponseCurve(curveCanvas, params, playback.sampleRate || 48000);
  });
}

async function bootstrap(): Promise<void> {
  renderShell();
  buildEqBandsDom();
  wireEvents();

  const stage = document.getElementById("visualizer-stage");
  if (stage) {
    visualizer = new StudioVisualizer3D(stage);
  }

  try {
    const init = await getInitialState();
    params = init.params;
    presets = init.presets;
    devices = init.devices;
    playback = init.playback;
    if (playback.lastError) {
      setToast(playback.lastError, true);
    }
  } catch (err) {
    setToast(String(err), true);
  }

  renderDevices();
  renderPresetStrip();
  syncControlsFromParams();
  renderPlaybackUi();
  renderPlaylist();

  await subscribeSpectrum(handleSpectrumFrame);

  // Periodic lightweight playback position sync (500ms) while playing
  window.setInterval(async () => {
    if (playback.mode === "player" && playback.isPlaying && !isSeeking) {
      try {
        playback = await getPlaybackStatus();
        renderPlaybackUi();
      } catch {
        // Ignore transient status poll errors
      }
    }
  }, 500);
}

void bootstrap();
