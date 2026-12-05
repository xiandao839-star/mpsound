use crate::params::{AtomicSpectrum, NUM_FFT_BINS};
use rustfft::{num_complex::Complex, Fft, FftPlanner};
use std::f32::consts::PI;
use std::sync::Arc;

pub const FFT_SIZE: usize = 2048;
const HOP_SIZE: usize = 512;

/// Pre-allocated 64-bin logarithmic FFT analyzer.
/// Zero heap allocations during `push_sample` / spectrum computation on the audio thread.
pub struct FftAnalyzer {
    fft: Arc<dyn Fft<f32>>,
    window: Vec<f32>,
    ring: Vec<f32>,
    ring_pos: usize,
    samples_since_hop: usize,
    buffer: Vec<Complex<f32>>,
    scratch: Vec<Complex<f32>>,
    bin_ranges: [(usize, usize); NUM_FFT_BINS],
    smoothed: [f32; NUM_FFT_BINS],
}

impl FftAnalyzer {
    pub fn new(sample_rate: f32) -> Self {
        let mut planner = FftPlanner::<f32>::new();
        let fft = planner.plan_fft_forward(FFT_SIZE);
        let scratch_len = fft.get_inplace_scratch_len();

        let window: Vec<f32> = (0..FFT_SIZE)
            .map(|i| 0.5 * (1.0 - (2.0 * PI * i as f32 / (FFT_SIZE - 1) as f32).cos()))
            .collect();

        let bin_ranges = compute_log_bin_ranges(sample_rate.max(8000.0));

        Self {
            fft,
            window,
            ring: vec![0.0; FFT_SIZE],
            ring_pos: 0,
            samples_since_hop: 0,
            buffer: vec![Complex::new(0.0, 0.0); FFT_SIZE],
            scratch: vec![Complex::new(0.0, 0.0); scratch_len],
            bin_ranges,
            smoothed: [0.0; NUM_FFT_BINS],
        }
    }

    pub fn reset(&mut self) {
        self.ring.fill(0.0);
        self.ring_pos = 0;
        self.samples_since_hop = 0;
        self.smoothed = [0.0; NUM_FFT_BINS];
    }

    #[inline(always)]
    pub fn push_mono(&mut self, mono: f32, spectrum: &AtomicSpectrum) {
        self.ring[self.ring_pos] = mono;
        self.ring_pos += 1;
        if self.ring_pos >= FFT_SIZE {
            self.ring_pos = 0;
        }
        self.samples_since_hop += 1;
        if self.samples_since_hop >= HOP_SIZE {
            self.samples_since_hop = 0;
            self.compute_into(spectrum);
        }
    }

    fn compute_into(&mut self, spectrum: &AtomicSpectrum) {
        // Fill FFT buffer in chronological order with Hann window
        let mut idx = self.ring_pos;
        for i in 0..FFT_SIZE {
            self.buffer[i] = Complex::new(self.ring[idx] * self.window[i], 0.0);
            idx += 1;
            if idx >= FFT_SIZE {
                idx = 0;
            }
        }

        self.fft.process_with_scratch(&mut self.buffer, &mut self.scratch);

        // Normalize FFT magnitude (Hann coherent gain ≈ 0.5, single-sided * 2 => divide by FFT_SIZE * 0.25)
        let norm = 4.0 / (FFT_SIZE as f32);
        let floor_db = -72.0_f32;

        for b in 0..NUM_FFT_BINS {
            let (start, end) = self.bin_ranges[b];
            let mut max_mag = 0.0_f32;
            for k in start..=end {
                let c = self.buffer[k];
                let mag = (c.re * c.re + c.im * c.im).sqrt() * norm;
                if mag > max_mag {
                    max_mag = mag;
                }
            }
            let db = if max_mag > 1e-7 {
                20.0 * max_mag.log10()
            } else {
                floor_db
            };
            let normalized = ((db - floor_db) / (-floor_db)).clamp(0.0, 1.0);

            // Fast attack (0.65), smooth decay (0.20)
            let prev = self.smoothed[b];
            let next = if normalized > prev {
                prev + 0.65 * (normalized - prev)
            } else {
                prev + 0.20 * (normalized - prev)
            };
            self.smoothed[b] = next;
        }

        spectrum.write_bins(&self.smoothed);
    }
}

fn compute_log_bin_ranges(sample_rate: f32) -> [(usize, usize); NUM_FFT_BINS] {
    let min_hz = 24.0_f32;
    let max_hz = (sample_rate * 0.46).min(19500.0).max(4000.0);
    let nyquist_bins = FFT_SIZE / 2 - 1;
    let hz_per_bin = sample_rate / FFT_SIZE as f32;

    let mut ranges = [(1usize, 1usize); NUM_FFT_BINS];
    for i in 0..NUM_FFT_BINS {
        let t0 = i as f32 / NUM_FFT_BINS as f32;
        let t1 = (i + 1) as f32 / NUM_FFT_BINS as f32;
        let f0 = min_hz * (max_hz / min_hz).powf(t0);
        let f1 = min_hz * (max_hz / min_hz).powf(t1);
        let start = ((f0 / hz_per_bin).floor() as usize).clamp(1, nyquist_bins);
        let end = ((f1 / hz_per_bin).ceil() as usize).clamp(start, nyquist_bins);
        ranges[i] = (start, end);
    }
    ranges
}
