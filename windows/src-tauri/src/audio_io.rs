use cpal::traits::{DeviceTrait, HostTrait, StreamTrait};
use cpal::{SampleFormat, Stream, StreamConfig};
use mpsound_dsp::{AtomicDspState, AtomicSpectrum, DspEngine};
use ringbuf::traits::{Consumer, Observer, Producer, Split};
use ringbuf::HeapRb;
use serde::{Deserialize, Serialize};
use std::fs::File;
use std::path::Path;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::Arc;
use std::thread::{self, JoinHandle};
use std::time::Duration;
use symphonia::core::audio::SampleBuffer;
use symphonia::core::codecs::{DecoderOptions, CODEC_TYPE_NULL};
use symphonia::core::errors::Error as SymphoniaError;
use symphonia::core::formats::{FormatOptions, SeekMode, SeekTo};
use symphonia::core::io::MediaSourceStream;
use symphonia::core::meta::MetadataOptions;
use symphonia::core::probe::Hint;
use symphonia::core::units::Time;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AudioDeviceList {
    pub inputs: Vec<String>,
    pub outputs: Vec<String>,
    pub default_input: Option<String>,
    pub default_output: Option<String>,
    pub host_name: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaybackStatus {
    pub mode: String, // "idle" | "player" | "live"
    pub is_playing: bool,
    pub track_path: Option<String>,
    pub track_title: Option<String>,
    pub position_secs: f64,
    pub duration_secs: f64,
    pub sample_rate: u32,
    pub input_device: Option<String>,
    pub output_device: Option<String>,
    pub last_error: Option<String>,
}

impl Default for PlaybackStatus {
    fn default() -> Self {
        Self {
            mode: "idle".to_string(),
            is_playing: false,
            track_path: None,
            track_title: None,
            position_secs: 0.0,
            duration_secs: 0.0,
            sample_rate: 48_000,
            input_device: None,
            output_device: None,
            last_error: None,
        }
    }
}

struct ActiveAudioSession {
    _input_stream: Option<Stream>,
    _output_stream: Stream,
    stop_flag: Arc<AtomicBool>,
    paused_flag: Arc<AtomicBool>,
    seek_target_ms: Arc<AtomicU64>,
    position_ms: Arc<AtomicU64>,
    duration_ms: Arc<AtomicU64>,
    decoder_thread: Option<JoinHandle<()>>,
    mode: String,
    track_path: Option<String>,
    track_title: Option<String>,
    sample_rate: u32,
    input_device: Option<String>,
    output_device: Option<String>,
}

const NO_SEEK_SENTINEL: u64 = u64::MAX;

/// Cross-platform audio host helper: explicitly selects WASAPI on Windows for low-latency routing.
fn select_audio_host() -> cpal::Host {
    #[cfg(target_os = "windows")]
    {
        cpal::host_from_id(cpal::HostId::Wasapi).unwrap_or_else(|_| cpal::default_host())
    }
    #[cfg(not(target_os = "windows"))]
    {
        cpal::default_host()
    }
}

pub fn list_audio_devices() -> AudioDeviceList {
    let host = select_audio_host();
    let host_name = format!("{:?}", host.id());

    let inputs = host
        .input_devices()
        .map(|devs| devs.filter_map(|d| d.name().ok()).collect())
        .unwrap_or_default();
    let outputs = host
        .output_devices()
        .map(|devs| devs.filter_map(|d| d.name().ok()).collect())
        .unwrap_or_default();
    let default_input = host.default_input_device().and_then(|d| d.name().ok());
    let default_output = host.default_output_device().and_then(|d| d.name().ok());

    AudioDeviceList {
        inputs,
        outputs,
        default_input,
        default_output,
        host_name,
    }
}

pub struct AudioRouter {
    dsp_state: Arc<AtomicDspState>,
    spectrum: Arc<AtomicSpectrum>,
    session: Option<ActiveAudioSession>,
    last_error: Option<String>,
}

// `cpal::Stream` is !Send on some backends, so `AudioRouter` is always guarded inside a dedicated
// manager or accessed through a controlled thread-safe wrapper. On Linux/Windows ALSA/WASAPI,
// we manage streams exclusively on a dedicated AudioControl thread to keep everything Send + Sync!
impl AudioRouter {
    pub fn new(dsp_state: Arc<AtomicDspState>, spectrum: Arc<AtomicSpectrum>) -> Self {
        Self {
            dsp_state,
            spectrum,
            session: None,
            last_error: None,
        }
    }

    pub fn stop(&mut self) {
        if let Some(mut s) = self.session.take() {
            s.stop_flag.store(true, Ordering::SeqCst);
            s.paused_flag.store(true, Ordering::SeqCst);
            if let Some(in_stream) = s._input_stream.take() {
                let _ = in_stream.pause();
                drop(in_stream);
            }
            let _ = s._output_stream.pause();
            drop(s._output_stream);
            if let Some(handle) = s.decoder_thread.take() {
                let _ = handle.join();
            }
        }
        self.spectrum.decay_to_silence();
    }

    pub fn status(&self) -> PlaybackStatus {
        match &self.session {
            None => PlaybackStatus {
                last_error: self.last_error.clone(),
                ..Default::default()
            },
            Some(s) => {
                let paused = s.paused_flag.load(Ordering::Relaxed);
                let stopped = s.stop_flag.load(Ordering::Relaxed);
                PlaybackStatus {
                    mode: s.mode.clone(),
                    is_playing: !paused && !stopped,
                    track_path: s.track_path.clone(),
                    track_title: s.track_title.clone(),
                    position_secs: s.position_ms.load(Ordering::Relaxed) as f64 / 1000.0,
                    duration_secs: s.duration_ms.load(Ordering::Relaxed) as f64 / 1000.0,
                    sample_rate: s.sample_rate,
                    input_device: s.input_device.clone(),
                    output_device: s.output_device.clone(),
                    last_error: self.last_error.clone(),
                }
            }
        }
    }

    pub fn toggle_pause(&mut self) -> PlaybackStatus {
        if let Some(s) = &self.session {
            let cur = s.paused_flag.load(Ordering::Relaxed);
            s.paused_flag.store(!cur, Ordering::SeqCst);
            if !cur {
                self.spectrum.decay_to_silence();
            }
        }
        self.status()
    }

    pub fn seek(&mut self, position_secs: f64) -> PlaybackStatus {
        if let Some(s) = &self.session {
            let ms = (position_secs.max(0.0) * 1000.0).round() as u64;
            s.seek_target_ms.store(ms, Ordering::SeqCst);
            s.position_ms.store(ms, Ordering::Relaxed);
        }
        self.status()
    }

    pub fn start_live_passthrough(
        &mut self,
        input_name: Option<String>,
        output_name: Option<String>,
    ) -> Result<PlaybackStatus, String> {
        // Always cleanly tear down any existing player or live stream first to prevent overlap/echo
        self.stop();
        self.last_error = None;

        let host = select_audio_host();
        let in_device = find_input_device(&host, input_name.as_deref())?;
        let out_device = find_output_device(&host, output_name.as_deref())?;

        let in_name_actual = in_device.name().unwrap_or_else(|_| "Input".to_string());
        let out_name_actual = out_device.name().unwrap_or_else(|_| "Output".to_string());

        if is_feedback_loop_pair(&in_name_actual, &out_name_actual) {
            let msg = format!(
                "Feedback loop blocked: Input ('{in_name_actual}') and Output ('{out_name_actual}') form an audio loop. Choose a different output device."
            );
            self.last_error = Some(msg.clone());
            return Err(msg);
        }

        let in_supported = in_device
            .default_input_config()
            .map_err(|e| format!("Failed to read input config: {e}"))?;
        let out_supported = out_device
            .default_output_config()
            .map_err(|e| format!("Failed to read output config: {e}"))?;

        let in_channels = in_supported.channels() as usize;
        let out_channels = out_supported.channels() as usize;
        let sample_rate = out_supported.sample_rate().0;
        let in_sample_rate = in_supported.sample_rate().0;

        let in_config: StreamConfig = in_supported.clone().into();
        let out_config: StreamConfig = out_supported.clone().into();

        // ~150 ms lock-free ring buffer (stereo f32)
        let rb_cap = ((sample_rate as usize) * 2 / 6).max(8192);
        let rb = HeapRb::<f32>::new(rb_cap);
        let (mut prod, mut cons) = rb.split();

        let stop_flag = Arc::new(AtomicBool::new(false));
        let paused_flag = Arc::new(AtomicBool::new(false));
        let stop_in = stop_flag.clone();
        let paused_in = paused_flag.clone();
        let rate_ratio = in_sample_rate as f64 / sample_rate as f64;
        let mut frac_pos = 0.0_f64;

        let err_cb = |err| {
            eprintln!("cpal stream error: {err}");
        };

        let input_stream = match in_supported.sample_format() {
            SampleFormat::F32 => in_device.build_input_stream(
                &in_config,
                move |data: &[f32], _| {
                    if stop_in.load(Ordering::Relaxed) || paused_in.load(Ordering::Relaxed) {
                        return;
                    }
                    push_interleaved_to_stereo_rb(data, in_channels, rate_ratio, &mut frac_pos, &mut prod);
                },
                err_cb,
                None,
            ),
            SampleFormat::I16 => in_device.build_input_stream(
                &in_config,
                move |data: &[i16], _| {
                    if stop_in.load(Ordering::Relaxed) || paused_in.load(Ordering::Relaxed) {
                        return;
                    }
                    let frames = data.len() / in_channels.max(1);
                    for f in 0..frames {
                        let base = f * in_channels;
                        let l = data[base] as f32 / 32768.0;
                        let r = if in_channels > 1 {
                            data[base + 1] as f32 / 32768.0
                        } else {
                            l
                        };
                        let _ = prod.try_push(l);
                        let _ = prod.try_push(r);
                    }
                },
                err_cb,
                None,
            ),
            SampleFormat::U16 => in_device.build_input_stream(
                &in_config,
                move |data: &[u16], _| {
                    if stop_in.load(Ordering::Relaxed) || paused_in.load(Ordering::Relaxed) {
                        return;
                    }
                    let frames = data.len() / in_channels.max(1);
                    for f in 0..frames {
                        let base = f * in_channels;
                        let l = (data[base] as f32 - 32768.0) / 32768.0;
                        let r = if in_channels > 1 {
                            (data[base + 1] as f32 - 32768.0) / 32768.0
                        } else {
                            l
                        };
                        let _ = prod.try_push(l);
                        let _ = prod.try_push(r);
                    }
                },
                err_cb,
                None,
            ),
            other => return Err(format!("Unsupported input sample format: {other:?}")),
        }
        .map_err(|e| format!("Failed to open input stream: {e}"))?;

        let mut engine = DspEngine::new(
            sample_rate as f64,
            self.dsp_state.clone(),
            self.spectrum.clone(),
        );
        let stop_out = stop_flag.clone();
        let paused_out = paused_flag.clone();
        let spec_out = self.spectrum.clone();

        let output_stream = build_dsp_output_stream(
            &out_device,
            &out_config,
            out_supported.sample_format(),
            out_channels,
            move |frames: usize, out_stereo: &mut [f32]| {
                let needed = frames * 2;
                if stop_out.load(Ordering::Relaxed) || paused_out.load(Ordering::Relaxed) {
                    out_stereo[..needed].fill(0.0);
                    spec_out.decay_to_silence();
                    return;
                }
                for s in out_stereo[..needed].iter_mut() {
                    *s = cons.try_pop().unwrap_or(0.0);
                }
                engine.process_stereo_block(&mut out_stereo[..needed]);
            },
        )?;

        if let Err(e) = input_stream.play() {
            let _ = output_stream.pause();
            return Err(format!("Failed to start input stream: {e}"));
        }
        if let Err(e) = output_stream.play() {
            let _ = input_stream.pause();
            return Err(format!("Failed to start output stream: {e}"));
        }

        self.session = Some(ActiveAudioSession {
            _input_stream: Some(input_stream),
            _output_stream: output_stream,
            stop_flag,
            paused_flag,
            seek_target_ms: Arc::new(AtomicU64::new(NO_SEEK_SENTINEL)),
            position_ms: Arc::new(AtomicU64::new(0)),
            duration_ms: Arc::new(AtomicU64::new(0)),
            decoder_thread: None,
            mode: "live".to_string(),
            track_path: None,
            track_title: Some(format!("Live: {in_name_actual}")),
            sample_rate,
            input_device: Some(in_name_actual),
            output_device: Some(out_name_actual),
        });

        Ok(self.status())
    }

    pub fn play_file(
        &mut self,
        path: String,
        output_name: Option<String>,
    ) -> Result<PlaybackStatus, String> {
        self.stop();
        self.last_error = None;

        if !Path::new(&path).exists() {
            return Err(format!("Audio file not found: {path}"));
        }

        let host = select_audio_host();
        let out_device = find_output_device(&host, output_name.as_deref())?;
        let out_name_actual = out_device.name().unwrap_or_else(|_| "Output".to_string());
        let out_supported = out_device
            .default_output_config()
            .map_err(|e| format!("Failed to read output config: {e}"))?;
        let out_channels = out_supported.channels() as usize;
        let out_sample_rate = out_supported.sample_rate().0;
        let out_config: StreamConfig = out_supported.clone().into();

        // Probe file metadata before spawning decoder thread so invalid files report errors cleanly
        let (duration_ms_val, _) = probe_audio_file(&path)?;

        let rb_cap = ((out_sample_rate as usize) * 2).max(65_536); // ~1 second buffer
        let rb = HeapRb::<f32>::new(rb_cap);
        let (mut prod, mut cons) = rb.split();

        let stop_flag = Arc::new(AtomicBool::new(false));
        let paused_flag = Arc::new(AtomicBool::new(false));
        let seek_target_ms = Arc::new(AtomicU64::new(NO_SEEK_SENTINEL));
        let position_ms = Arc::new(AtomicU64::new(0));
        let duration_ms = Arc::new(AtomicU64::new(duration_ms_val));

        let dec_stop = stop_flag.clone();
        let dec_pause = paused_flag.clone();
        let dec_seek = seek_target_ms.clone();
        let dec_pos = position_ms.clone();
        let dec_path = path.clone();

        let decoder_thread = thread::Builder::new()
            .name("mpsound-symphonia-decoder".to_string())
            .spawn(move || {
                run_symphonia_decoder(
                    &dec_path,
                    out_sample_rate,
                    &mut prod,
                    &dec_stop,
                    &dec_pause,
                    &dec_seek,
                    &dec_pos,
                );
            })
            .map_err(|e| format!("Failed to spawn decoder thread: {e}"))?;

        let mut engine = DspEngine::new(
            out_sample_rate as f64,
            self.dsp_state.clone(),
            self.spectrum.clone(),
        );
        let paused_out = paused_flag.clone();
        let spec_out = self.spectrum.clone();
        let pos_out = position_ms.clone();
        let frames_per_ms = out_sample_rate as f64 / 1000.0;
        let mut played_frames_accum = 0.0_f64;

        let output_stream = build_dsp_output_stream(
            &out_device,
            &out_config,
            out_supported.sample_format(),
            out_channels,
            move |frames: usize, out_stereo: &mut [f32]| {
                if paused_out.load(Ordering::Relaxed) {
                    out_stereo[..frames * 2].fill(0.0);
                    spec_out.decay_to_silence();
                    return;
                }
                let needed = frames * 2;
                let mut got_audio = false;
                for s in out_stereo[..needed].iter_mut() {
                    if let Some(sample) = cons.try_pop() {
                        *s = sample;
                        got_audio = true;
                    } else {
                        *s = 0.0;
                    }
                }
                if got_audio {
                    engine.process_stereo_block(&mut out_stereo[..needed]);
                    played_frames_accum += frames as f64;
                    if played_frames_accum >= frames_per_ms * 40.0 {
                        let delta_ms = (played_frames_accum / frames_per_ms) as u64;
                        played_frames_accum -= delta_ms as f64 * frames_per_ms;
                        pos_out.fetch_add(delta_ms, Ordering::Relaxed);
                    }
                } else {
                    spec_out.decay_to_silence();
                }
            },
        )?;

        output_stream
            .play()
            .map_err(|e| format!("Failed to start playback stream: {e}"))?;

        let track_title = Path::new(&path)
            .file_name()
            .and_then(|n| n.to_str())
            .map(|s| s.to_string())
            .unwrap_or_else(|| path.clone());

        self.session = Some(ActiveAudioSession {
            _input_stream: None,
            _output_stream: output_stream,
            stop_flag,
            paused_flag,
            seek_target_ms,
            position_ms,
            duration_ms,
            decoder_thread: Some(decoder_thread),
            mode: "player".to_string(),
            track_path: Some(path),
            track_title: Some(track_title),
            sample_rate: out_sample_rate,
            input_device: None,
            output_device: Some(out_name_actual),
        });

        Ok(self.status())
    }
}

fn probe_audio_file(path: &str) -> Result<(u64, u32), String> {
    let file = File::open(path).map_err(|e| format!("Cannot open file: {e}"))?;
    let mss = MediaSourceStream::new(Box::new(file), Default::default());
    let mut hint = Hint::new();
    if let Some(ext) = Path::new(path).extension().and_then(|e| e.to_str()) {
        hint.with_extension(ext);
    }
    let probed = symphonia::default::get_probe()
        .format(&hint, mss, &FormatOptions::default(), &MetadataOptions::default())
        .map_err(|e| format!("Unsupported audio format: {e}"))?;

    let track = probed
        .format
        .tracks()
        .iter()
        .find(|t| t.codec_params.codec != CODEC_TYPE_NULL)
        .ok_or_else(|| "No playable audio track found".to_string())?;

    let sr = track.codec_params.sample_rate.unwrap_or(44_100);
    let duration_ms = match (track.codec_params.n_frames, track.codec_params.time_base) {
        (Some(frames), Some(tb)) => {
            let t = tb.calc_time(frames);
            (t.seconds * 1000) + (t.frac * 1000.0) as u64
        }
        (Some(frames), None) => ((frames as f64 / sr as f64) * 1000.0) as u64,
        _ => 0,
    };
    Ok((duration_ms, sr))
}

fn run_symphonia_decoder<P: Producer<Item = f32> + Observer>(
    path: &str,
    out_sample_rate: u32,
    prod: &mut P,
    stop_flag: &AtomicBool,
    paused_flag: &AtomicBool,
    seek_target_ms: &AtomicU64,
    position_ms: &AtomicU64,
) {
    let Ok(file) = File::open(path) else { return };
    let mss = MediaSourceStream::new(Box::new(file), Default::default());
    let mut hint = Hint::new();
    if let Some(ext) = Path::new(path).extension().and_then(|e| e.to_str()) {
        hint.with_extension(ext);
    }
    let Ok(mut probed) = symphonia::default::get_probe().format(
        &hint,
        mss,
        &FormatOptions::default(),
        &MetadataOptions::default(),
    ) else {
        return;
    };

    let Some(track) = probed
        .format
        .tracks()
        .iter()
        .find(|t| t.codec_params.codec != CODEC_TYPE_NULL)
    else {
        return;
    };
    let track_id = track.id;
    let src_sr = track.codec_params.sample_rate.unwrap_or(44_100);
    let Ok(mut decoder) =
        symphonia::default::get_codecs().make(&track.codec_params, &DecoderOptions::default())
    else {
        return;
    };

    let rate_ratio = src_sr as f64 / out_sample_rate.max(8000) as f64;
    let mut sample_buf: Option<SampleBuffer<f32>> = None;

    while !stop_flag.load(Ordering::Relaxed) {
        let seek_req = seek_target_ms.swap(NO_SEEK_SENTINEL, Ordering::SeqCst);
        if seek_req != NO_SEEK_SENTINEL {
            let secs = seek_req as f64 / 1000.0;
            let _ = probed.format.seek(
                SeekMode::Coarse,
                SeekTo::Time {
                    time: Time::from(secs),
                    track_id: Some(track_id),
                },
            );
            decoder.reset();
            position_ms.store(seek_req, Ordering::Relaxed);
        }

        if paused_flag.load(Ordering::Relaxed) {
            thread::sleep(Duration::from_millis(15));
            continue;
        }

        let packet = match probed.format.next_packet() {
            Ok(pkt) => pkt,
            Err(SymphoniaError::IoError(_)) => {
                // End of track reached — wait briefly then mark stopped
                thread::sleep(Duration::from_millis(150));
                stop_flag.store(true, Ordering::SeqCst);
                break;
            }
            Err(_) => continue,
        };

        if packet.track_id() != track_id {
            continue;
        }

        let decoded = match decoder.decode(&packet) {
            Ok(d) => d,
            Err(_) => continue,
        };

        let spec = *decoded.spec();
        let channels = spec.channels.count().max(1);
        let buf = sample_buf.get_or_insert_with(|| SampleBuffer::<f32>::new(decoded.capacity() as u64, spec));
        if buf.capacity() < decoded.capacity() {
            *buf = SampleBuffer::<f32>::new(decoded.capacity() as u64, spec);
        }
        buf.copy_interleaved_ref(decoded);
        let samples = buf.samples();
        let in_frames = samples.len() / channels;
        if in_frames == 0 {
            continue;
        }

        // Linear-resampling stereo feed into lock-free ring buffer
        let mut src_pos = 0.0_f64;
        while (src_pos as usize) < in_frames && !stop_flag.load(Ordering::Relaxed) {
            if seek_target_ms.load(Ordering::Relaxed) != NO_SEEK_SENTINEL {
                break;
            }
            while prod.vacant_len() < 4 && !stop_flag.load(Ordering::Relaxed) {
                thread::sleep(Duration::from_millis(4));
            }
            let idx0 = src_pos as usize;
            let idx1 = (idx0 + 1).min(in_frames - 1);
            let frac = (src_pos - idx0 as f64) as f32;

            let l0 = samples[idx0 * channels];
            let r0 = if channels > 1 { samples[idx0 * channels + 1] } else { l0 };
            let l1 = samples[idx1 * channels];
            let r1 = if channels > 1 { samples[idx1 * channels + 1] } else { l1 };

            let l = l0 + frac * (l1 - l0);
            let r = r0 + frac * (r1 - r0);
            let _ = prod.try_push(l);
            let _ = prod.try_push(r);

            src_pos += rate_ratio;
        }
    }
}

fn push_interleaved_to_stereo_rb<P: Producer<Item = f32>>(
    data: &[f32],
    in_channels: usize,
    rate_ratio: f64,
    frac_pos: &mut f64,
    prod: &mut P,
) {
    let ch = in_channels.max(1);
    let in_frames = data.len() / ch;
    if in_frames == 0 {
        return;
    }
    let mut pos = *frac_pos;
    while (pos as usize) < in_frames {
        let idx = pos as usize;
        let base = idx * ch;
        let l = data[base];
        let r = if ch > 1 { data[base + 1] } else { l };
        let _ = prod.try_push(l);
        let _ = prod.try_push(r);
        pos += rate_ratio;
    }
    *frac_pos = pos - in_frames as f64;
    if *frac_pos < 0.0 {
        *frac_pos = 0.0;
    }
}

fn find_input_device(host: &cpal::Host, preferred: Option<&str>) -> Result<cpal::Device, String> {
    if let Some(name) = preferred {
        if let Ok(mut devs) = host.input_devices() {
            if let Some(dev) = devs.find(|d| d.name().ok().as_deref() == Some(name)) {
                return Ok(dev);
            }
        }
    }
    host.default_input_device()
        .ok_or_else(|| "No audio input device available".to_string())
}

fn find_output_device(host: &cpal::Host, preferred: Option<&str>) -> Result<cpal::Device, String> {
    if let Some(name) = preferred {
        if let Ok(mut devs) = host.output_devices() {
            if let Some(dev) = devs.find(|d| d.name().ok().as_deref() == Some(name)) {
                return Ok(dev);
            }
        }
    }
    host.default_output_device()
        .ok_or_else(|| "No audio output device available".to_string())
}

fn build_dsp_output_stream<F>(
    device: &cpal::Device,
    config: &StreamConfig,
    format: SampleFormat,
    out_channels: usize,
    mut render_stereo: F,
) -> Result<Stream, String>
where
    F: FnMut(usize, &mut [f32]) + Send + 'static,
{
    let ch = out_channels.max(1);
    let err_cb = |err| eprintln!("cpal output error: {err}");
    // Pre-allocated stereo work buffer inside the real-time callback (zero allocation!)
    let mut stereo_buf = vec![0.0f32; 8192 * 2];

    match format {
        SampleFormat::F32 => device.build_output_stream(
            config,
            move |data: &mut [f32], _| {
                let total_frames = data.len() / ch;
                let mut offset = 0;
                while offset < total_frames {
                    let chunk = (total_frames - offset).min(8192);
                    render_stereo(chunk, &mut stereo_buf[..chunk * 2]);
                    for f in 0..chunk {
                        let l = stereo_buf[f * 2];
                        let r = stereo_buf[f * 2 + 1];
                        let base = (offset + f) * ch;
                        data[base] = l;
                        if ch > 1 {
                            data[base + 1] = r;
                        }
                        for extra in 2..ch {
                            data[base + extra] = 0.0;
                        }
                    }
                    offset += chunk;
                }
            },
            err_cb,
            None,
        ),
        SampleFormat::I16 => device.build_output_stream(
            config,
            move |data: &mut [i16], _| {
                let total_frames = data.len() / ch;
                let mut offset = 0;
                while offset < total_frames {
                    let chunk = (total_frames - offset).min(8192);
                    render_stereo(chunk, &mut stereo_buf[..chunk * 2]);
                    for f in 0..chunk {
                        let l = (stereo_buf[f * 2].clamp(-1.0, 1.0) * 32767.0) as i16;
                        let r = (stereo_buf[f * 2 + 1].clamp(-1.0, 1.0) * 32767.0) as i16;
                        let base = (offset + f) * ch;
                        data[base] = l;
                        if ch > 1 {
                            data[base + 1] = r;
                        }
                        for extra in 2..ch {
                            data[base + extra] = 0;
                        }
                    }
                    offset += chunk;
                }
            },
            err_cb,
            None,
        ),
        SampleFormat::U16 => device.build_output_stream(
            config,
            move |data: &mut [u16], _| {
                let total_frames = data.len() / ch;
                let mut offset = 0;
                while offset < total_frames {
                    let chunk = (total_frames - offset).min(8192);
                    render_stereo(chunk, &mut stereo_buf[..chunk * 2]);
                    for f in 0..chunk {
                        let l = ((stereo_buf[f * 2].clamp(-1.0, 1.0) * 0.5 + 0.5) * 65535.0) as u16;
                        let r = ((stereo_buf[f * 2 + 1].clamp(-1.0, 1.0) * 0.5 + 0.5) * 65535.0) as u16;
                        let base = (offset + f) * ch;
                        data[base] = l;
                        if ch > 1 {
                            data[base + 1] = r;
                        }
                        for extra in 2..ch {
                            data[base + extra] = 32768;
                        }
                    }
                    offset += chunk;
                }
            },
            err_cb,
            None,
        ),
        other => return Err(format!("Unsupported output sample format: {other:?}")),
    }
    .map_err(|e| format!("Failed to build output stream: {e}"))
}

impl Drop for AudioRouter {
    fn drop(&mut self) {
        self.stop();
    }
}

/// Detects direct input/output device collisions and virtual-cable self-loops
/// (e.g., VB-Cable Output routed back into VB-Cable Input).
pub fn is_feedback_loop_pair(input_name: &str, output_name: &str) -> bool {
    let a = input_name.trim().to_ascii_lowercase();
    let b = output_name.trim().to_ascii_lowercase();
    if a.is_empty() || b.is_empty() {
        return false;
    }
    if a == b {
        return true;
    }
    // VB-Cable / Virtual Audio Cable self-loop check:
    // Input "CABLE Output (VB-Audio Virtual Cable)" -> Output "CABLE Input (VB-Audio Virtual Cable)"
    let strip_dir = |s: &str| {
        s.replace("output", "")
            .replace("input", "")
            .split_whitespace()
            .collect::<Vec<_>>()
            .join(" ")
    };
    let is_virtual_cable = (a.contains("cable") || a.contains("vb-audio") || a.contains("voicemeeter"))
        && (b.contains("cable") || b.contains("vb-audio") || b.contains("voicemeeter"));
    if is_virtual_cable && strip_dir(&a) == strip_dir(&b) {
        return true;
    }
    false
}

