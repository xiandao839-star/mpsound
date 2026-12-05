use serde::{Deserialize, Serialize};
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};

pub const NUM_EQ_BANDS: usize = 10;
pub const NUM_FFT_BINS: usize = 64;

pub const ISO_BAND_FREQS_HZ: [f64; NUM_EQ_BANDS] = [
    31.25, 62.5, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0,
];

/// Serializable DSP parameter snapshot shared between UI, persistence, and APO export.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DspParams {
    pub bypass: bool,
    pub eq_enabled: bool,
    pub band_gains_db: [f32; NUM_EQ_BANDS],
    pub band_q: [f32; NUM_EQ_BANDS],
    pub bass_boost_enabled: bool,
    pub bass_boost_freq_hz: f32,
    pub bass_boost_gain_db: f32,
    pub auto_gain_enabled: bool,
    pub stereo_width: f32,
    pub crossfeed_enabled: bool,
    pub loudness_enabled: bool,
    pub loudness_gain_db: f32,
    pub channel_balance: f32,
    pub limiter_enabled: bool,
    pub limiter_ceiling_db: f32,
}

impl Default for DspParams {
    fn default() -> Self {
        Self {
            bypass: false,
            eq_enabled: true,
            band_gains_db: [0.0; NUM_EQ_BANDS],
            band_q: [1.414; NUM_EQ_BANDS],
            bass_boost_enabled: false,
            bass_boost_freq_hz: 80.0,
            bass_boost_gain_db: 4.0,
            auto_gain_enabled: true,
            stereo_width: 1.0,
            crossfeed_enabled: false,
            loudness_enabled: false,
            loudness_gain_db: 0.0,
            channel_balance: 0.0,
            limiter_enabled: true,
            limiter_ceiling_db: -0.3,
        }
    }
}

impl DspParams {
    pub fn sanitized(mut self) -> Self {
        for i in 0..NUM_EQ_BANDS {
            self.band_gains_db[i] = sanitize_clamp(self.band_gains_db[i], -15.0, 15.0, 0.0);
            self.band_q[i] = sanitize_clamp(self.band_q[i], 0.4, 6.0, 1.414);
        }
        self.bass_boost_freq_hz = sanitize_clamp(self.bass_boost_freq_hz, 10.0, 150.0, 80.0);
        self.bass_boost_gain_db = sanitize_clamp(self.bass_boost_gain_db, 0.0, 30.0, 0.0);
        self.stereo_width = sanitize_clamp(self.stereo_width, 0.0, 2.0, 1.0);
        self.loudness_gain_db = sanitize_clamp(self.loudness_gain_db, 0.0, 20.0, 0.0);
        self.channel_balance = sanitize_clamp(self.channel_balance, -1.0, 1.0, 0.0);
        self.limiter_ceiling_db = sanitize_clamp(self.limiter_ceiling_db, -6.0, -0.05, -0.3);
        self
    }
}

#[inline]
fn sanitize_clamp(v: f32, min: f32, max: f32, fallback: f32) -> f32 {
    if v.is_finite() {
        v.clamp(min, max)
    } else {
        fallback
    }
}

/// Lock-free atomic DSP parameter store. Safe for real-time audio callbacks (zero Mutex, zero allocation).
pub struct AtomicDspState {
    bypass: AtomicBool,
    eq_enabled: AtomicBool,
    band_gains_db: [AtomicU32; NUM_EQ_BANDS],
    band_q: [AtomicU32; NUM_EQ_BANDS],
    bass_boost_enabled: AtomicBool,
    bass_boost_freq_hz: AtomicU32,
    bass_boost_gain_db: AtomicU32,
    auto_gain_enabled: AtomicBool,
    stereo_width: AtomicU32,
    crossfeed_enabled: AtomicBool,
    loudness_enabled: AtomicBool,
    loudness_gain_db: AtomicU32,
    channel_balance: AtomicU32,
    limiter_enabled: AtomicBool,
    limiter_ceiling_db: AtomicU32,
    generation: AtomicU64,
}

impl Default for AtomicDspState {
    fn default() -> Self {
        Self::new(DspParams::default())
    }
}

impl AtomicDspState {
    pub fn new(initial: DspParams) -> Self {
        let p = initial.sanitized();
        Self {
            bypass: AtomicBool::new(p.bypass),
            eq_enabled: AtomicBool::new(p.eq_enabled),
            band_gains_db: std::array::from_fn(|i| AtomicU32::new(p.band_gains_db[i].to_bits())),
            band_q: std::array::from_fn(|i| AtomicU32::new(p.band_q[i].to_bits())),
            bass_boost_enabled: AtomicBool::new(p.bass_boost_enabled),
            bass_boost_freq_hz: AtomicU32::new(p.bass_boost_freq_hz.to_bits()),
            bass_boost_gain_db: AtomicU32::new(p.bass_boost_gain_db.to_bits()),
            auto_gain_enabled: AtomicBool::new(p.auto_gain_enabled),
            stereo_width: AtomicU32::new(p.stereo_width.to_bits()),
            crossfeed_enabled: AtomicBool::new(p.crossfeed_enabled),
            loudness_enabled: AtomicBool::new(p.loudness_enabled),
            loudness_gain_db: AtomicU32::new(p.loudness_gain_db.to_bits()),
            channel_balance: AtomicU32::new(p.channel_balance.to_bits()),
            limiter_enabled: AtomicBool::new(p.limiter_enabled),
            limiter_ceiling_db: AtomicU32::new(p.limiter_ceiling_db.to_bits()),
            generation: AtomicU64::new(1),
        }
    }

    pub fn store(&self, params: &DspParams) {
        let p = params.clone().sanitized();
        self.bypass.store(p.bypass, Ordering::Relaxed);
        self.eq_enabled.store(p.eq_enabled, Ordering::Relaxed);
        for i in 0..NUM_EQ_BANDS {
            self.band_gains_db[i].store(p.band_gains_db[i].to_bits(), Ordering::Relaxed);
            self.band_q[i].store(p.band_q[i].to_bits(), Ordering::Relaxed);
        }
        self.bass_boost_enabled.store(p.bass_boost_enabled, Ordering::Relaxed);
        self.bass_boost_freq_hz.store(p.bass_boost_freq_hz.to_bits(), Ordering::Relaxed);
        self.bass_boost_gain_db.store(p.bass_boost_gain_db.to_bits(), Ordering::Relaxed);
        self.auto_gain_enabled.store(p.auto_gain_enabled, Ordering::Relaxed);
        self.stereo_width.store(p.stereo_width.to_bits(), Ordering::Relaxed);
        self.crossfeed_enabled.store(p.crossfeed_enabled, Ordering::Relaxed);
        self.loudness_enabled.store(p.loudness_enabled, Ordering::Relaxed);
        self.loudness_gain_db.store(p.loudness_gain_db.to_bits(), Ordering::Relaxed);
        self.channel_balance.store(p.channel_balance.to_bits(), Ordering::Relaxed);
        self.limiter_enabled.store(p.limiter_enabled, Ordering::Relaxed);
        self.limiter_ceiling_db.store(p.limiter_ceiling_db.to_bits(), Ordering::Relaxed);
        self.generation.fetch_add(1, Ordering::Release);
    }

    #[inline]
    pub fn generation(&self) -> u64 {
        self.generation.load(Ordering::Acquire)
    }

    #[inline]
    pub fn load(&self) -> DspParams {
        let mut band_gains_db = [0.0f32; NUM_EQ_BANDS];
        let mut band_q = [1.414f32; NUM_EQ_BANDS];
        for i in 0..NUM_EQ_BANDS {
            band_gains_db[i] = f32::from_bits(self.band_gains_db[i].load(Ordering::Relaxed));
            band_q[i] = f32::from_bits(self.band_q[i].load(Ordering::Relaxed));
        }
        DspParams {
            bypass: self.bypass.load(Ordering::Relaxed),
            eq_enabled: self.eq_enabled.load(Ordering::Relaxed),
            band_gains_db,
            band_q,
            bass_boost_enabled: self.bass_boost_enabled.load(Ordering::Relaxed),
            bass_boost_freq_hz: f32::from_bits(self.bass_boost_freq_hz.load(Ordering::Relaxed)),
            bass_boost_gain_db: f32::from_bits(self.bass_boost_gain_db.load(Ordering::Relaxed)),
            auto_gain_enabled: self.auto_gain_enabled.load(Ordering::Relaxed),
            stereo_width: f32::from_bits(self.stereo_width.load(Ordering::Relaxed)),
            crossfeed_enabled: self.crossfeed_enabled.load(Ordering::Relaxed),
            loudness_enabled: self.loudness_enabled.load(Ordering::Relaxed),
            loudness_gain_db: f32::from_bits(self.loudness_gain_db.load(Ordering::Relaxed)),
            channel_balance: f32::from_bits(self.channel_balance.load(Ordering::Relaxed)),
            limiter_enabled: self.limiter_enabled.load(Ordering::Relaxed),
            limiter_ceiling_db: f32::from_bits(self.limiter_ceiling_db.load(Ordering::Relaxed)),
        }
    }
}

/// Lock-free telemetry snapshot streamed from the real-time audio thread to the UI.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SpectrumFrame {
    pub bins: Vec<f32>,
    pub peak_left: f32,
    pub peak_right: f32,
    pub limiter_gr_db: f32,
    pub auto_gain_db: f32,
}

pub struct AtomicSpectrum {
    bins: [AtomicU32; NUM_FFT_BINS],
    peak_left: AtomicU32,
    peak_right: AtomicU32,
    limiter_gr_db: AtomicU32,
    auto_gain_db: AtomicU32,
}

impl Default for AtomicSpectrum {
    fn default() -> Self {
        Self::new()
    }
}

impl AtomicSpectrum {
    pub fn new() -> Self {
        Self {
            bins: std::array::from_fn(|_| AtomicU32::new(0.0f32.to_bits())),
            peak_left: AtomicU32::new(0.0f32.to_bits()),
            peak_right: AtomicU32::new(0.0f32.to_bits()),
            limiter_gr_db: AtomicU32::new(0.0f32.to_bits()),
            auto_gain_db: AtomicU32::new(0.0f32.to_bits()),
        }
    }

    #[inline]
    pub fn write_bins(&self, new_bins: &[f32; NUM_FFT_BINS]) {
        for i in 0..NUM_FFT_BINS {
            self.bins[i].store(new_bins[i].to_bits(), Ordering::Relaxed);
        }
    }

    #[inline]
    pub fn write_meters(&self, peak_l: f32, peak_r: f32, limiter_gr_db: f32, auto_gain_db: f32) {
        self.peak_left.store(peak_l.to_bits(), Ordering::Relaxed);
        self.peak_right.store(peak_r.to_bits(), Ordering::Relaxed);
        self.limiter_gr_db.store(limiter_gr_db.to_bits(), Ordering::Relaxed);
        self.auto_gain_db.store(auto_gain_db.to_bits(), Ordering::Relaxed);
    }

    pub fn decay_to_silence(&self) {
        for i in 0..NUM_FFT_BINS {
            let cur = f32::from_bits(self.bins[i].load(Ordering::Relaxed));
            let next = if cur < 0.002 { 0.0 } else { cur * 0.85 };
            self.bins[i].store(next.to_bits(), Ordering::Relaxed);
        }
        self.peak_left.store(0.0f32.to_bits(), Ordering::Relaxed);
        self.peak_right.store(0.0f32.to_bits(), Ordering::Relaxed);
        self.limiter_gr_db.store(0.0f32.to_bits(), Ordering::Relaxed);
    }

    pub fn read_frame(&self) -> SpectrumFrame {
        let mut out = Vec::with_capacity(NUM_FFT_BINS);
        for i in 0..NUM_FFT_BINS {
            out.push(f32::from_bits(self.bins[i].load(Ordering::Relaxed)));
        }
        SpectrumFrame {
            bins: out,
            peak_left: f32::from_bits(self.peak_left.load(Ordering::Relaxed)),
            peak_right: f32::from_bits(self.peak_right.load(Ordering::Relaxed)),
            limiter_gr_db: f32::from_bits(self.limiter_gr_db.load(Ordering::Relaxed)),
            auto_gain_db: f32::from_bits(self.auto_gain_db.load(Ordering::Relaxed)),
        }
    }
}
