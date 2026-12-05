import { invoke } from "@tauri-apps/api/core";
import { listen, type UnlistenFn } from "@tauri-apps/api/event";
import { open, save } from "@tauri-apps/plugin-dialog";
import type {
  AudioDeviceList,
  DesktopPreset,
  DspParams,
  InitialStatePayload,
  PlaybackStatus,
  SpectrumFrame,
} from "./types";
import { defaultDspParams } from "./types";

export function isTauriRuntime(): boolean {
  return typeof window !== "undefined" && "__TAURI_INTERNALS__" in window;
}

export async function getInitialState(): Promise<InitialStatePayload> {
  if (!isTauriRuntime()) {
    return {
      params: defaultDspParams(),
      presets: [],
      devices: {
        inputs: [],
        outputs: [],
        defaultInput: null,
        defaultOutput: null,
        hostName: "Browser Preview",
      },
      playback: {
        mode: "idle",
        isPlaying: false,
        trackPath: null,
        trackTitle: null,
        positionSecs: 0,
        durationSecs: 0,
        sampleRate: 48000,
        inputDevice: null,
        outputDevice: null,
        lastError: "Run inside Tauri desktop app for live WASAPI & Symphonia audio I/O.",
      },
    };
  }
  return invoke<InitialStatePayload>("get_initial_state");
}

export async function updateDspParams(params: DspParams): Promise<DspParams> {
  if (!isTauriRuntime()) return params;
  return invoke<DspParams>("update_dsp_params", { params });
}

export async function getAudioDevices(): Promise<AudioDeviceList> {
  if (!isTauriRuntime()) {
    return {
      inputs: [],
      outputs: [],
      defaultInput: null,
      defaultOutput: null,
      hostName: "Browser Preview",
    };
  }
  return invoke<AudioDeviceList>("get_audio_devices");
}

export async function startLivePassthrough(
  inputName: string | null,
  outputName: string | null
): Promise<PlaybackStatus> {
  return invoke<PlaybackStatus>("start_live_passthrough", { inputName, outputName });
}

export async function playerLoadAndPlay(
  path: string,
  outputName: string | null
): Promise<PlaybackStatus> {
  return invoke<PlaybackStatus>("player_load_and_play", { path, outputName });
}

export async function playerTogglePause(): Promise<PlaybackStatus> {
  return invoke<PlaybackStatus>("player_toggle_pause");
}

export async function playerSeek(positionSecs: number): Promise<PlaybackStatus> {
  return invoke<PlaybackStatus>("player_seek", { positionSecs });
}

export async function stopAudioMode(): Promise<PlaybackStatus> {
  return invoke<PlaybackStatus>("stop_audio_mode");
}

export async function getPlaybackStatus(): Promise<PlaybackStatus> {
  if (!isTauriRuntime()) {
    return {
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
  }
  return invoke<PlaybackStatus>("get_playback_status");
}

export async function saveCustomPreset(
  name: string,
  params: DspParams
): Promise<DesktopPreset[]> {
  return invoke<DesktopPreset[]>("save_custom_preset", { name, params });
}

export async function deleteCustomPreset(id: string): Promise<DesktopPreset[]> {
  return invoke<DesktopPreset[]>("delete_custom_preset", { id });
}

export async function exportApoConfig(
  params: DspParams,
  filePath: string | null
): Promise<string> {
  return invoke<string>("export_apo_config", { params, filePath });
}

export async function pickAudioFiles(): Promise<string[]> {
  if (!isTauriRuntime()) return [];
  const selected = await open({
    multiple: true,
    title: "Add Audio Tracks to MPSound Pro",
    filters: [
      {
        name: "Audio Files",
        extensions: ["mp3", "wav", "flac", "ogg", "oga"],
      },
    ],
  });
  if (!selected) return [];
  return Array.isArray(selected) ? selected : [selected];
}

export async function pickApoSavePath(): Promise<string | null> {
  if (!isTauriRuntime()) return null;
  const path = await save({
    title: "Export Equalizer APO Configuration",
    defaultPath: "config.txt",
    filters: [{ name: "Equalizer APO Config", extensions: ["txt"] }],
  });
  return path ?? null;
}

export async function subscribeSpectrum(
  onFrame: (frame: SpectrumFrame) => void
): Promise<UnlistenFn> {
  if (!isTauriRuntime()) {
    return () => {};
  }
  return listen<SpectrumFrame>("spectrum-frame", (event) => {
    onFrame(event.payload);
  });
}
