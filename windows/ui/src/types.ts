export const ISO_BANDS_HZ = [
  31.25, 62.5, 125, 250, 500, 1000, 2000, 4000, 8000, 16000,
] as const;

export const ISO_BAND_LABELS = [
  "31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k",
] as const;

export interface DspParams {
  bypass: boolean;
  eqEnabled: boolean;
  bandGainsDb: number[];
  bandQ: number[];
  bassBoostEnabled: boolean;
  bassBoostFreqHz: number;
  bassBoostGainDb: number;
  autoGainEnabled: boolean;
  stereoWidth: number;
  crossfeedEnabled: boolean;
  loudnessEnabled: boolean;
  loudnessGainDb: number;
  channelBalance: number;
  limiterEnabled: boolean;
  limiterCeilingDb: number;
}

export interface DesktopPreset {
  id: string;
  name: string;
  category: string;
  isCustom: boolean;
  gains10Db: number[];
  fullParams?: DspParams | null;
}

export interface AudioDeviceList {
  inputs: string[];
  outputs: string[];
  defaultInput: string | null;
  defaultOutput: string | null;
  hostName: string;
}

export interface PlaybackStatus {
  mode: "idle" | "player" | "live";
  isPlaying: boolean;
  trackPath: string | null;
  trackTitle: string | null;
  positionSecs: number;
  durationSecs: number;
  sampleRate: number;
  inputDevice: string | null;
  outputDevice: string | null;
  lastError: string | null;
}

export interface SpectrumFrame {
  bins: number[];
  peakLeft: number;
  peakRight: number;
  limiterGrDb: number;
  autoGainDb: number;
}

export interface InitialStatePayload {
  params: DspParams;
  presets: DesktopPreset[];
  devices: AudioDeviceList;
  playback: PlaybackStatus;
}

export interface PlaylistItem {
  path: string;
  title: string;
}

export function defaultDspParams(): DspParams {
  return {
    bypass: false,
    eqEnabled: true,
    bandGainsDb: [0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    bandQ: [1.414, 1.414, 1.414, 1.414, 1.414, 1.414, 1.414, 1.414, 1.414, 1.414],
    bassBoostEnabled: false,
    bassBoostFreqHz: 80,
    bassBoostGainDb: 4,
    autoGainEnabled: true,
    stereoWidth: 1.0,
    crossfeedEnabled: false,
    loudnessEnabled: false,
    loudnessGainDb: 0,
    channelBalance: 0,
    limiterEnabled: true,
    limiterCeilingDb: -0.3,
  };
}
