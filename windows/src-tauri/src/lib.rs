mod audio_io;
mod presets;

use audio_io::{list_audio_devices, AudioDeviceList, AudioRouter, PlaybackStatus};
use mpsound_dsp::{export_equalizer_apo_config, AtomicDspState, AtomicSpectrum, DspParams};
use presets::{DesktopPreset, PresetStore};
use serde::Serialize;
use std::fs;
use std::sync::mpsc::{self, Sender};
use std::sync::Arc;
use std::thread;
use std::time::Duration;
use tauri::{Emitter, State};

enum AudioCmd {
    StartLive {
        input_name: Option<String>,
        output_name: Option<String>,
        reply: Sender<Result<PlaybackStatus, String>>,
    },
    PlayFile {
        path: String,
        output_name: Option<String>,
        reply: Sender<Result<PlaybackStatus, String>>,
    },
    TogglePause {
        reply: Sender<PlaybackStatus>,
    },
    Seek {
        position_secs: f64,
        reply: Sender<PlaybackStatus>,
    },
    Stop {
        reply: Sender<PlaybackStatus>,
    },
    Status {
        reply: Sender<PlaybackStatus>,
    },
    Shutdown {
        reply: Sender<()>,
    },
}

struct AppState {
    dsp_state: Arc<AtomicDspState>,
    preset_store: PresetStore,
    audio_tx: Sender<AudioCmd>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct InitialStatePayload {
    params: DspParams,
    presets: Vec<DesktopPreset>,
    devices: AudioDeviceList,
    playback: PlaybackStatus,
}

#[tauri::command]
fn get_initial_state(state: State<'_, AppState>) -> Result<InitialStatePayload, String> {
    let (tx, rx) = mpsc::channel();
    state
        .audio_tx
        .send(AudioCmd::Status { reply: tx })
        .map_err(|e| e.to_string())?;
    let playback = rx.recv().map_err(|e| e.to_string())?;
    Ok(InitialStatePayload {
        params: state.dsp_state.load(),
        presets: state.preset_store.load_all_presets(),
        devices: list_audio_devices(),
        playback,
    })
}

#[tauri::command]
fn update_dsp_params(params: DspParams, state: State<'_, AppState>) -> Result<DspParams, String> {
    let sanitized = params.sanitized();
    state.dsp_state.store(&sanitized);
    state.preset_store.save_active_params(&sanitized);
    Ok(sanitized)
}

#[tauri::command]
fn get_audio_devices() -> AudioDeviceList {
    list_audio_devices()
}

#[tauri::command]
fn start_live_passthrough(
    input_name: Option<String>,
    output_name: Option<String>,
    state: State<'_, AppState>,
) -> Result<PlaybackStatus, String> {
    let (tx, rx) = mpsc::channel();
    state
        .audio_tx
        .send(AudioCmd::StartLive {
            input_name,
            output_name,
            reply: tx,
        })
        .map_err(|e| e.to_string())?;
    rx.recv().map_err(|e| e.to_string())?
}

#[tauri::command]
fn player_load_and_play(
    path: String,
    output_name: Option<String>,
    state: State<'_, AppState>,
) -> Result<PlaybackStatus, String> {
    let (tx, rx) = mpsc::channel();
    state
        .audio_tx
        .send(AudioCmd::PlayFile {
            path,
            output_name,
            reply: tx,
        })
        .map_err(|e| e.to_string())?;
    rx.recv().map_err(|e| e.to_string())?
}

#[tauri::command]
fn player_toggle_pause(state: State<'_, AppState>) -> Result<PlaybackStatus, String> {
    let (tx, rx) = mpsc::channel();
    state
        .audio_tx
        .send(AudioCmd::TogglePause { reply: tx })
        .map_err(|e| e.to_string())?;
    rx.recv().map_err(|e| e.to_string())
}

#[tauri::command]
fn player_seek(position_secs: f64, state: State<'_, AppState>) -> Result<PlaybackStatus, String> {
    let (tx, rx) = mpsc::channel();
    state
        .audio_tx
        .send(AudioCmd::Seek {
            position_secs,
            reply: tx,
        })
        .map_err(|e| e.to_string())?;
    rx.recv().map_err(|e| e.to_string())
}

#[tauri::command]
fn stop_audio_mode(state: State<'_, AppState>) -> Result<PlaybackStatus, String> {
    let (tx, rx) = mpsc::channel();
    state
        .audio_tx
        .send(AudioCmd::Stop { reply: tx })
        .map_err(|e| e.to_string())?;
    rx.recv().map_err(|e| e.to_string())
}

#[tauri::command]
fn get_playback_status(state: State<'_, AppState>) -> Result<PlaybackStatus, String> {
    let (tx, rx) = mpsc::channel();
    state
        .audio_tx
        .send(AudioCmd::Status { reply: tx })
        .map_err(|e| e.to_string())?;
    rx.recv().map_err(|e| e.to_string())
}

#[tauri::command]
fn save_custom_preset(
    name: String,
    params: DspParams,
    state: State<'_, AppState>,
) -> Result<Vec<DesktopPreset>, String> {
    state.preset_store.save_custom_preset(name, params)?;
    Ok(state.preset_store.load_all_presets())
}

#[tauri::command]
fn delete_custom_preset(
    id: String,
    state: State<'_, AppState>,
) -> Result<Vec<DesktopPreset>, String> {
    state.preset_store.delete_custom_preset(&id)
}

#[tauri::command]
fn export_apo_config(params: DspParams, file_path: Option<String>) -> Result<String, String> {
    let config_txt = export_equalizer_apo_config(&params);
    if let Some(path) = file_path {
        fs::write(&path, &config_txt).map_err(|e| format!("Failed to write APO config: {e}"))?;
    }
    Ok(config_txt)
}

fn shutdown_audio_cleanly(audio_tx: &Sender<AudioCmd>, app_shutdown: &Arc<std::sync::atomic::AtomicBool>) {
    app_shutdown.store(true, std::sync::atomic::Ordering::SeqCst);
    let (tx, rx) = mpsc::channel();
    if audio_tx.send(AudioCmd::Shutdown { reply: tx }).is_ok() {
        let _ = rx.recv_timeout(Duration::from_millis(800));
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let preset_store = PresetStore::new();
    let initial_params = preset_store.load_active_params();
    let dsp_state = Arc::new(AtomicDspState::new(initial_params));
    let spectrum = Arc::new(AtomicSpectrum::new());
    let app_shutdown = Arc::new(std::sync::atomic::AtomicBool::new(false));

    // Dedicated audio control thread owns non-Send cpal::Stream handles cleanly on all platforms
    let (audio_tx, audio_rx) = mpsc::channel::<AudioCmd>();
    let router_dsp = dsp_state.clone();
    let router_spec = spectrum.clone();
    thread::Builder::new()
        .name("mpsound-audio-controller".to_string())
        .spawn(move || {
            let mut router = AudioRouter::new(router_dsp, router_spec);
            while let Ok(cmd) = audio_rx.recv() {
                match cmd {
                    AudioCmd::StartLive {
                        input_name,
                        output_name,
                        reply,
                    } => {
                        let _ = reply.send(router.start_live_passthrough(input_name, output_name));
                    }
                    AudioCmd::PlayFile {
                        path,
                        output_name,
                        reply,
                    } => {
                        let _ = reply.send(router.play_file(path, output_name));
                    }
                    AudioCmd::TogglePause { reply } => {
                        let _ = reply.send(router.toggle_pause());
                    }
                    AudioCmd::Seek {
                        position_secs,
                        reply,
                    } => {
                        let _ = reply.send(router.seek(position_secs));
                    }
                    AudioCmd::Stop { reply } => {
                        router.stop();
                        let _ = reply.send(router.status());
                    }
                    AudioCmd::Status { reply } => {
                        let _ = reply.send(router.status());
                    }
                    AudioCmd::Shutdown { reply } => {
                        router.stop();
                        let _ = reply.send(());
                        break;
                    }
                }
            }
            router.stop();
        })
        .expect("Failed to spawn audio controller thread");

    let audio_tx_window = audio_tx.clone();
    let audio_tx_exit = audio_tx.clone();
    let shutdown_window = app_shutdown.clone();
    let shutdown_exit = app_shutdown.clone();
    let shutdown_emitter = app_shutdown.clone();

    let app_state = AppState {
        dsp_state,
        preset_store,
        audio_tx,
    };

    let spectrum_for_emitter = spectrum.clone();

    let app = tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .manage(app_state)
        .on_window_event(move |_window, event| {
            if matches!(
                event,
                tauri::WindowEvent::CloseRequested { .. } | tauri::WindowEvent::Destroyed
            ) {
                shutdown_audio_cleanly(&audio_tx_window, &shutdown_window);
            }
        })
        .setup(move |app| {
            let handle = app.handle().clone();
            thread::Builder::new()
                .name("mpsound-fft-emitter".to_string())
                .spawn(move || {
                    while !shutdown_emitter.load(std::sync::atomic::Ordering::Relaxed) {
                        let frame = spectrum_for_emitter.read_frame();
                        let _ = handle.emit("spectrum-frame", &frame);
                        thread::sleep(Duration::from_millis(33)); // ~30 Hz live FFT telemetry stream
                    }
                })
                .expect("Failed to spawn FFT emitter thread");
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_initial_state,
            update_dsp_params,
            get_audio_devices,
            start_live_passthrough,
            player_load_and_play,
            player_toggle_pause,
            player_seek,
            stop_audio_mode,
            get_playback_status,
            save_custom_preset,
            delete_custom_preset,
            export_apo_config,
        ])
        .build(tauri::generate_context!())
        .expect("error while building MPSound Pro Tauri application");

    app.run(move |_app_handle, event| {
        if matches!(
            event,
            tauri::RunEvent::ExitRequested { .. } | tauri::RunEvent::Exit
        ) {
            shutdown_audio_cleanly(&audio_tx_exit, &shutdown_exit);
        }
    });
}
