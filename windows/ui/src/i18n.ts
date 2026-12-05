export type Lang = "vi" | "en";

const STORAGE_KEY = "mpsound_lang";

export const TRANSLATIONS = {
  vi: {
    appSubtitle: "Phòng Thu DSP Rust Thời Gian Thực • RBJ Biquad + Limiter Chống Vỡ Tiếng",
    meterGr: "GR",
    meterAuto: "Tự bù",
    bypassOn: "Bỏ qua (Bypass): BẬT",
    bypassOff: "Bỏ qua (Bypass): TẮT",
    ecoOn: "Tiết kiệm GPU (Eco): BẬT",
    ecoOff: "Tiết kiệm GPU (Eco): TẮT",
    exportApo: "Xuất APO config.txt",
    spectrumTitle: "Phổ Tần 3D FFT (64 Dải Trực Tiếp)",
    vizWebgl: "60 FPS WebGL",
    vizSuspended: "Đã tạm dừng GPU",
    ecoBannerTitle: "Chế Độ Eco Đang Bật — Đã Tạm Dừng WebGL GPU",
    ecoBannerDesc: "Lõi xử lý âm thanh DSP vẫn hoạt động đầy đủ với mức tiêu thụ GPU gần bằng 0.",
    eqCurveTitle: "Đường Cong Đáp Tuyến Tần Số EQ",
    presetsCount: (n: number) => `Bộ Preset (${n} đồng bộ)`,
    presetPlaceholder: "Tên preset tùy chỉnh...",
    savePreset: "Lưu Preset",
    resetFlat: "Đưa về Phẳng (Flat)",
    deletePresetTooltip: "Xóa preset tùy chỉnh",
    eqDeckTitle: "Equalizer 10 Dải Tần (Gain ±15 dB & Hệ Số Q)",
    eqActive: "Bật EQ",
    eqSliderTooltip: "Nhấn đúp để đặt về 0 dB",
    bassTitle: "Tăng Bass Pre-EQ",
    enable: "Bật",
    bassGainLabel: "Độ lợi Low-Shelf",
    bassFreqLabel: "Tần số cắt",
    loudnessCardTitle: "Âm Lượng & Limiter Chống Vỡ",
    autoGain: "Tự động bù Gain",
    loudnessBoost: "Tăng âm lượng",
    limiterCeiling: "Ngưỡng Limiter",
    stereoCardTitle: "Âm Trường & Cân Bằng L/R",
    crossfeed: "Crossfeed tai nghe",
    stereoWidth: "Độ rộng âm trường (M/S)",
    channelBalance: "Cân bằng Trái / Phải",
    balanceCenter: "Giữa",
    balanceLeft: (pct: number) => `Trái ${pct}%`,
    balanceRight: (pct: number) => `Phải ${pct}%`,
    tabPlayer: "Trình Phát Nhạc (FLAC / MP3 / WAV / OGG)",
    tabLive: "Live WASAPI (VB-Cable / Mic)",
    openAudioFiles: "+ Mở Tệp Nhạc",
    prevTrack: "Bài trước",
    play: "Phát",
    pause: "Tạm dừng",
    nextTrack: "Bài tiếp",
    stop: "Dừng",
    emptyPlaylist:
      'Chưa có bài hát nào. Nhấn "+ Mở Tệp Nhạc" để thêm tệp MP3, WAV, FLAC hoặc OGG.',
    playingBadge: "Đang phát",
    liveInputLabel: "Thiết bị đầu vào (VD: CABLE Output / Virtual Cable)",
    liveOutputLabel: "Thiết bị đầu ra (Tai nghe / DAC / Loa)",
    refreshDevices: "Làm mới",
    startLiveDsp: "Bắt đầu Live DSP",
    systemDefault: "Mặc định hệ thống",
    defaultSuffix: " (Mặc định)",
    statusIdle: (host: string) => `Đang chờ • Audio Host: ${host}`,
    statusPlaying: (sr: number, title: string) => `ĐANG PHÁT • ${sr} Hz • ${title}`,
    statusPaused: (sr: number, title: string) => `TẠM DỪNG • ${sr} Hz • ${title}`,
    statusLive: (sr: number, inp: string, out: string) =>
      `LIVE WASAPI • ${sr} Hz • ${inp} → ${out}`,
    warnLoopTitle: "Đã chặn vòng lặp âm thanh (Feedback Loop)",
    warnLoopDesc:
      "Thiết bị Đầu vào và Đầu ra đang trùng nhau (hoặc nối vòng cùng một VB-Cable). Hãy chọn thiết bị Đầu ra khác (Tai nghe/Loa) để tránh tiếng hú/vọng.",
    warnMicTitle: "Cảnh báo vọng tiếng (Đang chọn Microphone)",
    warnMicDesc:
      'Để tránh bị vọng/hú khi dùng Mic: hãy tắt "Listen to this device" trong Windows Sound Settings, dùng tai nghe thay vì loa ngoài, hoặc chọn VB-Cable (CABLE Output) để xử lý nhạc hệ thống.',
    toastDeletedPreset: (name: string) => `Đã xóa preset tùy chỉnh "${name}".`,
    toastSavedPreset: (name: string) => `Đã lưu preset tùy chỉnh "${name}".`,
    toastExportedFile: (path: string) => `Đã xuất cấu hình Equalizer APO tới: ${path}`,
    toastExportedClip: "Đã tạo và sao chép Equalizer APO config.txt vào clipboard.",
    toastPlaying: (title: string) => `Đang phát: ${title}`,
    toastDevicesRefreshed: (ins: number, outs: number) =>
      `Đã tìm thấy ${ins} thiết bị đầu vào, ${outs} thiết bị đầu ra.`,
    toastLiveStarted: "Đã kích hoạt luồng Live WASAPI DSP.",
    toastLiveStopped: "Đã dừng hẳn luồng Live WASAPI.",
    toastStoppedSwitch: "Đã dừng luồng Live WASAPI khi chuyển sang Trình phát nhạc.",
    toastLoopBlocked:
      "Không thể khởi chạy: Đầu vào và Đầu ra trùng nhau sẽ gây lặp vòng/vọng tiếng.",
  },
  en: {
    appSubtitle: "Real-Time Rust DSP Studio • RBJ Biquad + True-Peak Limiter",
    meterGr: "GR",
    meterAuto: "Auto",
    bypassOn: "Bypass: ON",
    bypassOff: "Bypass: OFF",
    ecoOn: "Eco Mode: ON (GPU Off)",
    ecoOff: "Eco Mode: OFF",
    exportApo: "Export APO config.txt",
    spectrumTitle: "3D FFT Spectrum (Live 64-Bin)",
    vizWebgl: "60 FPS WebGL",
    vizSuspended: "GPU Suspended",
    ecoBannerTitle: "Eco Mode Active — WebGL GPU Suspended",
    ecoBannerDesc: "Audio DSP continues running at full precision with near-zero GPU usage.",
    eqCurveTitle: "EQ Frequency Response Curve",
    presetsCount: (n: number) => `Presets (${n} Synced)`,
    presetPlaceholder: "Custom preset name...",
    savePreset: "Save Preset",
    resetFlat: "Reset Flat",
    deletePresetTooltip: "Delete custom preset",
    eqDeckTitle: "10-Band Parametric / Graphic Equalizer (Gain ±15 dB & Q-Factor)",
    eqActive: "EQ Active",
    eqSliderTooltip: "Double-click to reset to 0 dB",
    bassTitle: "Pre-EQ Bass Boost",
    enable: "Enable",
    bassGainLabel: "Low-Shelf Gain",
    bassFreqLabel: "Cutoff Frequency",
    loudnessCardTitle: "Loudness & True-Peak Limiter",
    autoGain: "Auto-Gain",
    loudnessBoost: "Loudness Boost",
    limiterCeiling: "Limiter Ceiling",
    stereoCardTitle: "Stereo Stage & Balance",
    crossfeed: "Crossfeed",
    stereoWidth: "Stereo Width (M/S)",
    channelBalance: "Channel Balance (L / R)",
    balanceCenter: "Center",
    balanceLeft: (pct: number) => `L ${pct}%`,
    balanceRight: (pct: number) => `R ${pct}%`,
    tabPlayer: "Music Player (FLAC / MP3 / WAV / OGG)",
    tabLive: "Live WASAPI Pass-Through (VB-Cable / Mic)",
    openAudioFiles: "+ Open Audio Files",
    prevTrack: "Prev",
    play: "Play",
    pause: "Pause",
    nextTrack: "Next",
    stop: "Stop",
    emptyPlaylist:
      'No tracks loaded. Click "+ Open Audio Files" to add MP3, WAV, FLAC, or OGG files.',
    playingBadge: "Playing",
    liveInputLabel: "Input Device (e.g. CABLE Output / Virtual Cable)",
    liveOutputLabel: "Output Device (Headphones / DAC / Speakers)",
    refreshDevices: "Refresh",
    startLiveDsp: "Start Live DSP",
    systemDefault: "System Default",
    defaultSuffix: " (Default)",
    statusIdle: (host: string) => `Idle • Host: ${host}`,
    statusPlaying: (sr: number, title: string) => `PLAYING • ${sr} Hz • ${title}`,
    statusPaused: (sr: number, title: string) => `PAUSED • ${sr} Hz • ${title}`,
    statusLive: (sr: number, inp: string, out: string) =>
      `LIVE WASAPI • ${sr} Hz • ${inp} → ${out}`,
    warnLoopTitle: "Audio Feedback Loop Blocked",
    warnLoopDesc:
      "Input and Output refer to the same device (or the same VB-Cable pair). Select a different Output device (Headphones/Speakers) to prevent audio feedback.",
    warnMicTitle: "Echo Warning (Microphone Selected)",
    warnMicDesc:
      'To avoid echo/feedback: disable "Listen to this device" in Windows Sound Settings, wear headphones instead of speakers, or use VB-Cable (CABLE Output) for system audio.',
    toastDeletedPreset: (name: string) => `Deleted custom preset "${name}".`,
    toastSavedPreset: (name: string) => `Saved custom preset "${name}".`,
    toastExportedFile: (path: string) => `Exported Equalizer APO config to: ${path}`,
    toastExportedClip: "Equalizer APO config.txt generated & copied to clipboard.",
    toastPlaying: (title: string) => `Playing: ${title}`,
    toastDevicesRefreshed: (ins: number, outs: number) =>
      `Detected ${ins} inputs, ${outs} outputs.`,
    toastLiveStarted: "Live WASAPI DSP pass-through active.",
    toastLiveStopped: "Live WASAPI stream stopped cleanly.",
    toastStoppedSwitch: "Stopped Live WASAPI stream while switching to Music Player.",
    toastLoopBlocked:
      "Blocked: Input and Output devices match and would create a feedback loop.",
  },
} as const;

export type Dict = (typeof TRANSLATIONS)[Lang];

export function loadSavedLang(): Lang {
  try {
    const saved = window.localStorage.getItem(STORAGE_KEY);
    if (saved === "vi" || saved === "en") return saved;
  } catch {
    // Ignore storage access errors in restricted contexts
  }
  return "vi";
}

export function saveLang(lang: Lang): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, lang);
  } catch {
    // Ignore storage access errors
  }
}
