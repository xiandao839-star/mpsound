use crate::apo::estimate_auto_gain_db;
use crate::biquad::{BiquadCoeffs, StereoBiquad};
use crate::fft::FftAnalyzer;
use crate::limiter::{db_to_lin, LookaheadLimiter};
use crate::params::{
    AtomicDspState, AtomicSpectrum, DspParams, ISO_BAND_FREQS_HZ, NUM_EQ_BANDS,
};
use std::sync::Arc;

const COEFF_UPDATE_STRIDE: usize = 64;

/// Lock-free, real-time stereo DSP engine.
/// Zero heap allocations and zero Mutex locks inside `process_frame` / `process_stereo_block`.
pub struct DspEngine {
    sample_rate: f64,
    state: Arc<AtomicDspState>,
    spectrum: Arc<AtomicSpectrum>,
    last_gen: u64,
    target: DspParams,

    // Smoothed scalar parameters (per-sample exponential smoothing)
    smooth_coeff: f32,
    smooth_band_gains: [f32; NUM_EQ_BANDS],
    smooth_band_q: [f32; NUM_EQ_BANDS],
    smooth_bass_freq: f32,
    smooth_bass_gain: f32,
    smooth_wet_mix: f32,
    smooth_auto_gain_lin: f32,
    smooth_loudness_lin: f32,
    smooth_stereo_width: f32,
    smooth_crossfeed_mix: f32,
    smooth_bal_left: f32,
    smooth_bal_right: f32,

    // Pre-allocated filter stages
    bass_shelf: StereoBiquad,
    eq_bands: [StereoBiquad; NUM_EQ_BANDS],
    crossfeed_lp: StereoBiquad,
    limiter: LookaheadLimiter,
    fft: FftAnalyzer,

    // Counter for sub-block biquad coefficient updates (avoids per-sample trig)
    subblock_counter: usize,
    cached_auto_gain_db: f32,
}

impl DspEngine {
    pub fn new(
        sample_rate: f64,
        state: Arc<AtomicDspState>,
        spectrum: Arc<AtomicSpectrum>,
    ) -> Self {
        let sr = sample_rate.max(8000.0);
        let target = state.load();
        let last_gen = state.generation();
        // ~12 ms exponential smoothing time constant
        let smooth_coeff = (1.0 - (-1.0 / (0.012 * sr as f32)).exp()).clamp(1e-5, 0.25);

        let bass_gain = if target.bass_boost_enabled {
            target.bass_boost_gain_db
        } else {
            0.0
        };
        let bass_shelf = StereoBiquad::new(BiquadCoeffs::low_shelf(
            sr,
            target.bass_boost_freq_hz as f64,
            0.707,
            bass_gain as f64,
        ));
        let eq_bands = std::array::from_fn(|i| {
            let g = if target.eq_enabled {
                target.band_gains_db[i]
            } else {
                0.0
            };
            StereoBiquad::new(BiquadCoeffs::peaking_eq(
                sr,
                ISO_BAND_FREQS_HZ[i],
                target.band_q[i] as f64,
                g as f64,
            ))
        });
        let crossfeed_lp = StereoBiquad::new(BiquadCoeffs::low_pass(sr, 700.0, 0.707));
        let limiter = LookaheadLimiter::new(sr as f32, target.limiter_ceiling_db);
        let fft = FftAnalyzer::new(sr as f32);

        let auto_gain_db = if target.auto_gain_enabled {
            estimate_auto_gain_db(&target)
        } else {
            0.0
        };
        let (bal_l, bal_r) = balance_gains(target.channel_balance);

        Self {
            sample_rate: sr,
            state,
            spectrum,
            last_gen,
            smooth_coeff,
            smooth_band_gains: if target.eq_enabled {
                target.band_gains_db
            } else {
                [0.0; NUM_EQ_BANDS]
            },
            smooth_band_q: target.band_q,
            smooth_bass_freq: target.bass_boost_freq_hz,
            smooth_bass_gain: bass_gain,
            smooth_wet_mix: if target.bypass { 0.0 } else { 1.0 },
            smooth_auto_gain_lin: db_to_lin(auto_gain_db),
            smooth_loudness_lin: if target.loudness_enabled {
                db_to_lin(target.loudness_gain_db)
            } else {
                1.0
            },
            smooth_stereo_width: target.stereo_width,
            smooth_crossfeed_mix: if target.crossfeed_enabled { 0.22 } else { 0.0 },
            smooth_bal_left: bal_l,
            smooth_bal_right: bal_r,
            bass_shelf,
            eq_bands,
            crossfeed_lp,
            limiter,
            fft,
            subblock_counter: 0,
            cached_auto_gain_db: auto_gain_db,
            target,
        }
    }

    pub fn reset(&mut self) {
        self.bass_shelf.reset();
        for b in &mut self.eq_bands {
            b.reset();
        }
        self.crossfeed_lp.reset();
        self.limiter.reset();
        self.fft.reset();
    }

    #[inline]
    fn poll_atomic_params(&mut self) {
        let gen = self.state.generation();
        if gen != self.last_gen {
            self.last_gen = gen;
            self.target = self.state.load();
            self.limiter.set_ceiling_db(self.target.limiter_ceiling_db);
            self.cached_auto_gain_db = if self.target.auto_gain_enabled {
                estimate_auto_gain_db(&self.target)
            } else {
                0.0
            };
        }
    }

    /// Update smoothed filter coefficients on a 64-sample cadence to prevent clicks with low CPU cost.
    fn update_smoothed_filters(&mut self) {
        let block_alpha = (1.0 - (1.0 - self.smooth_coeff).powi(COEFF_UPDATE_STRIDE as i32)).clamp(0.02, 0.5);

        let target_bass_gain = if self.target.bass_boost_enabled {
            self.target.bass_boost_gain_db
        } else {
            0.0
        };
        let bass_dirty = (self.smooth_bass_gain - target_bass_gain).abs() > 1e-3
            || (self.smooth_bass_freq - self.target.bass_boost_freq_hz).abs() > 1e-2;
        if bass_dirty {
            self.smooth_bass_gain += block_alpha * (target_bass_gain - self.smooth_bass_gain);
            self.smooth_bass_freq +=
                block_alpha * (self.target.bass_boost_freq_hz - self.smooth_bass_freq);
            if (self.smooth_bass_gain - target_bass_gain).abs() < 1e-3 {
                self.smooth_bass_gain = target_bass_gain;
            }
            if (self.smooth_bass_freq - self.target.bass_boost_freq_hz).abs() < 1e-2 {
                self.smooth_bass_freq = self.target.bass_boost_freq_hz;
            }
            self.bass_shelf.set_coeffs(BiquadCoeffs::low_shelf(
                self.sample_rate,
                self.smooth_bass_freq as f64,
                0.707,
                self.smooth_bass_gain as f64,
            ));
        }

        for i in 0..NUM_EQ_BANDS {
            let tg = if self.target.eq_enabled {
                self.target.band_gains_db[i]
            } else {
                0.0
            };
            let tq = self.target.band_q[i];
            let dirty = (self.smooth_band_gains[i] - tg).abs() > 1e-3
                || (self.smooth_band_q[i] - tq).abs() > 1e-3;
            if dirty {
                self.smooth_band_gains[i] += block_alpha * (tg - self.smooth_band_gains[i]);
                self.smooth_band_q[i] += block_alpha * (tq - self.smooth_band_q[i]);
                if (self.smooth_band_gains[i] - tg).abs() < 1e-3 {
                    self.smooth_band_gains[i] = tg;
                }
                if (self.smooth_band_q[i] - tq).abs() < 1e-3 {
                    self.smooth_band_q[i] = tq;
                }
                self.eq_bands[i].set_coeffs(BiquadCoeffs::peaking_eq(
                    self.sample_rate,
                    ISO_BAND_FREQS_HZ[i],
                    self.smooth_band_q[i] as f64,
                    self.smooth_band_gains[i] as f64,
                ));
            }
        }
    }

    /// Process a single stereo frame (zero allocation, zero lock).
    #[inline(always)]
    pub fn process_frame(&mut self, in_l: f32, in_r: f32) -> (f32, f32) {
        let dry_l = if in_l.is_finite() { in_l } else { 0.0 };
        let dry_r = if in_r.is_finite() { in_r } else { 0.0 };

        if self.subblock_counter == 0 {
            self.poll_atomic_params();
            self.update_smoothed_filters();
        }
        self.subblock_counter += 1;
        if self.subblock_counter >= COEFF_UPDATE_STRIDE {
            self.subblock_counter = 0;
        }

        // Smooth scalar targets per sample
        let c = self.smooth_coeff;
        let target_wet = if self.target.bypass { 0.0 } else { 1.0 };
        let target_auto = db_to_lin(self.cached_auto_gain_db);
        let target_loud = if self.target.loudness_enabled {
            db_to_lin(self.target.loudness_gain_db)
        } else {
            1.0
        };
        let target_cross = if self.target.crossfeed_enabled {
            0.22
        } else {
            0.0
        };
        let (target_bl, target_br) = balance_gains(self.target.channel_balance);

        self.smooth_wet_mix += c * (target_wet - self.smooth_wet_mix);
        self.smooth_auto_gain_lin += c * (target_auto - self.smooth_auto_gain_lin);
        self.smooth_loudness_lin += c * (target_loud - self.smooth_loudness_lin);
        self.smooth_stereo_width += c * (self.target.stereo_width - self.smooth_stereo_width);
        self.smooth_crossfeed_mix += c * (target_cross - self.smooth_crossfeed_mix);
        self.smooth_bal_left += c * (target_bl - self.smooth_bal_left);
        self.smooth_bal_right += c * (target_br - self.smooth_bal_right);

        // 1. Pre-EQ Low-Shelf Bass Boost
        let (mut l, mut r) = self.bass_shelf.process_frame(dry_l, dry_r);

        // 2. 10-Band Peaking EQ cascade
        for band in &mut self.eq_bands {
            (l, r) = band.process_frame(l, r);
        }

        // 3. Auto-Gain Compensation
        l *= self.smooth_auto_gain_lin;
        r *= self.smooth_auto_gain_lin;

        // 4. Mid-Side Stereo Width
        let mid = 0.5 * (l + r);
        let side = 0.5 * (l - r) * self.smooth_stereo_width;
        l = mid + side;
        r = mid - side;

        // 5. Optional Headphone Crossfeed (low-passed opposite channel bleed)
        let (lp_l, lp_r) = self.crossfeed_lp.process_frame(l, r);
        if self.smooth_crossfeed_mix > 1e-4 {
            let cf = self.smooth_crossfeed_mix;
            let norm = 1.0 / (1.0 + cf);
            let next_l = (l + lp_r * cf) * norm;
            let next_r = (r + lp_l * cf) * norm;
            l = next_l;
            r = next_r;
        }

        // 6. Loudness Makeup Gain + L/R Channel Balance
        l *= self.smooth_loudness_lin * self.smooth_bal_left;
        r *= self.smooth_loudness_lin * self.smooth_bal_right;

        // 7. True-Peak Lookahead Soft Limiter (strict <= 0 dBFS ceiling)
        let (lim_l, lim_r) = self.limiter.process_frame(l, r, self.target.limiter_enabled);

        // 8. Smooth Bypass dry/wet blend
        let wet = self.smooth_wet_mix;
        let dry = 1.0 - wet;
        let out_l = sanitize_sample(lim_l * wet + dry_l * dry);
        let out_r = sanitize_sample(lim_r * wet + dry_r * dry);

        // 9. Feed 64-bin FFT Analyzer
        self.fft.push_mono(0.5 * (out_l + out_r), &self.spectrum);

        (out_l, out_r)
    }

    /// Process an interleaved stereo buffer in place (`[L0, R0, L1, R1, ...]`).
    pub fn process_stereo_block(&mut self, interleaved: &mut [f32]) {
        self.poll_atomic_params();
        let mut peak_l = 0.0_f32;
        let mut peak_r = 0.0_f32;

        let frames = interleaved.len() / 2;
        for f in 0..frames {
            let idx = f * 2;
            let (out_l, out_r) = self.process_frame(interleaved[idx], interleaved[idx + 1]);
            interleaved[idx] = out_l;
            interleaved[idx + 1] = out_r;
            let al = out_l.abs();
            let ar = out_r.abs();
            if al > peak_l {
                peak_l = al;
            }
            if ar > peak_r {
                peak_r = ar;
            }
        }

        self.spectrum.write_meters(
            peak_l.min(1.0),
            peak_r.min(1.0),
            self.limiter.last_gain_reduction_db(),
            self.cached_auto_gain_db,
        );
    }
}

/// Computes the exact analytical magnitude response (dB) of the combined EQ + Bass Boost chain.
pub fn compute_frequency_response_db(params: &DspParams, sample_rate: f64, freq_hz: f64) -> f64 {
    if params.bypass {
        return 0.0;
    }
    let mut total_db = 0.0;
    if params.bass_boost_enabled && params.bass_boost_gain_db.abs() > 1e-4 {
        let c = BiquadCoeffs::low_shelf(
            sample_rate,
            params.bass_boost_freq_hz as f64,
            0.707,
            params.bass_boost_gain_db as f64,
        );
        total_db += c.magnitude_db(freq_hz, sample_rate);
    }
    if params.eq_enabled {
        for i in 0..NUM_EQ_BANDS {
            if params.band_gains_db[i].abs() > 1e-4 {
                let c = BiquadCoeffs::peaking_eq(
                    sample_rate,
                    ISO_BAND_FREQS_HZ[i],
                    params.band_q[i] as f64,
                    params.band_gains_db[i] as f64,
                );
                total_db += c.magnitude_db(freq_hz, sample_rate);
            }
        }
    }
    total_db
}

#[inline(always)]
fn balance_gains(pan: f32) -> (f32, f32) {
    let p = pan.clamp(-1.0, 1.0);
    let left_db = if p > 0.0 { -20.0 * p } else { 0.0 };
    let right_db = if p < 0.0 { 20.0 * p } else { 0.0 };
    (db_to_lin(left_db), db_to_lin(right_db))
}

#[inline(always)]
fn sanitize_sample(x: f32) -> f32 {
    if x.is_finite() {
        x
    } else {
        0.0
    }
}
