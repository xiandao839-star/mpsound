pub mod apo;
pub mod biquad;
pub mod engine;
pub mod fft;
pub mod limiter;
pub mod params;

pub use apo::{estimate_auto_gain_db, export_equalizer_apo_config};
pub use biquad::{BiquadCoeffs, StereoBiquad};
pub use engine::{compute_frequency_response_db, DspEngine};
pub use params::{
    AtomicDspState, AtomicSpectrum, DspParams, SpectrumFrame, ISO_BAND_FREQS_HZ, NUM_EQ_BANDS,
    NUM_FFT_BINS,
};

#[cfg(test)]
mod tests {
    use super::*;
    use std::f32::consts::PI;
    use std::sync::Arc;

    fn measure_sine_rms(
        engine: &mut DspEngine,
        sample_rate: f32,
        freq_hz: f32,
        amp: f32,
        total_frames: usize,
        settle_frames: usize,
    ) -> f32 {
        let mut buf = vec![0.0f32; total_frames * 2];
        for i in 0..total_frames {
            let s = amp * (2.0 * PI * freq_hz * i as f32 / sample_rate).sin();
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        engine.process_stereo_block(&mut buf);

        let mut sum_sq = 0.0_f64;
        let count = (total_frames - settle_frames) as f64;
        for i in settle_frames..total_frames {
            let l = buf[i * 2] as f64;
            sum_sq += l * l;
        }
        (sum_sq / count).sqrt() as f32
    }

    #[test]
    fn test_peaking_eq_frequency_gain_accuracy() {
        let sr = 48_000.0;
        let mut params = DspParams::default();
        params.auto_gain_enabled = false;
        params.limiter_enabled = false;
        params.band_gains_db[5] = 6.0; // Band 5 = 1000 Hz, +6 dB
        params.band_q[5] = 1.414;

        let state = Arc::new(AtomicDspState::new(params.clone()));
        let spec = Arc::new(AtomicSpectrum::new());
        let mut engine = DspEngine::new(sr, state, spec);

        // Input amplitude 0.1 (-20 dBFS) stays well below clipping
        let input_amp = 0.1;
        let input_rms = input_amp / 2.0_f32.sqrt();
        let out_rms_1k = measure_sine_rms(&mut engine, sr as f32, 1000.0, input_amp, 24_000, 8_000);
        let gain_db_1k = 20.0 * (out_rms_1k / input_rms).log10();
        assert!(
            (gain_db_1k - 6.0).abs() < 0.35,
            "Expected ~+6.0 dB at 1 kHz, got {gain_db_1k:.2} dB"
        );

        // Far-off frequency (100 Hz) should be virtually untouched
        engine.reset();
        let out_rms_100 = measure_sine_rms(&mut engine, sr as f32, 100.0, input_amp, 24_000, 8_000);
        let gain_db_100 = 20.0 * (out_rms_100 / input_rms).log10();
        assert!(
            gain_db_100.abs() < 0.35,
            "Expected ~0 dB at 100 Hz, got {gain_db_100:.2} dB"
        );

        // Analytical response check matches time-domain measurement
        let analytical_1k = compute_frequency_response_db(&params, sr, 1000.0);
        assert!((analytical_1k - 6.0).abs() < 0.05);
    }

    #[test]
    fn test_low_shelf_bass_boost() {
        let sr = 48_000.0;
        let mut params = DspParams::default();
        params.auto_gain_enabled = false;
        params.limiter_enabled = false;
        params.bass_boost_enabled = true;
        params.bass_boost_freq_hz = 80.0;
        params.bass_boost_gain_db = 9.0;

        let state = Arc::new(AtomicDspState::new(params));
        let spec = Arc::new(AtomicSpectrum::new());
        let mut engine = DspEngine::new(sr, state, spec);

        let input_amp = 0.1;
        let input_rms = input_amp / 2.0_f32.sqrt();
        let out_low = measure_sine_rms(&mut engine, sr as f32, 40.0, input_amp, 32_000, 12_000);
        let gain_low = 20.0 * (out_low / input_rms).log10();
        assert!(
            gain_low > 6.5 && gain_low < 9.5,
            "Expected strong low-shelf boost at 40 Hz, got {gain_low:.2} dB"
        );

        engine.reset();
        let out_high = measure_sine_rms(&mut engine, sr as f32, 8000.0, input_amp, 24_000, 8_000);
        let gain_high = 20.0 * (out_high / input_rms).log10();
        assert!(
            gain_high.abs() < 0.25,
            "Expected ~0 dB at 8 kHz with 80 Hz low-shelf, got {gain_high:.2} dB"
        );
    }

    #[test]
    fn test_limiter_enforces_zero_dbfs_ceiling() {
        let sr = 48_000.0;
        let mut params = DspParams::default();
        params.auto_gain_enabled = false;
        params.band_gains_db = [15.0; NUM_EQ_BANDS];
        params.bass_boost_enabled = true;
        params.bass_boost_gain_db = 15.0;
        params.loudness_enabled = true;
        params.loudness_gain_db = 20.0;
        params.limiter_enabled = true;
        params.limiter_ceiling_db = -0.3;

        let state = Arc::new(AtomicDspState::new(params));
        let spec = Arc::new(AtomicSpectrum::new());
        let mut engine = DspEngine::new(sr, state, spec.clone());

        let mut buf = vec![0.0f32; 16_384 * 2];
        for i in 0..16_384 {
            let s = 0.95 * (2.0 * PI * 220.0 * i as f32 / sr as f32).sin();
            buf[i * 2] = s;
            buf[i * 2 + 1] = -s;
        }
        engine.process_stereo_block(&mut buf);

        for &sample in &buf {
            assert!(sample.is_finite(), "Limiter emitted non-finite sample");
            assert!(
                sample.abs() <= 1.0,
                "Limiter exceeded 0 dBFS ceiling: {sample}"
            );
        }
        let frame = spec.read_frame();
        assert!(
            frame.limiter_gr_db < -1.0,
            "Expected active gain reduction, got {} dB",
            frame.limiter_gr_db
        );
    }

    #[test]
    fn test_no_nan_or_inf_under_extreme_sweeps_and_poison_inputs() {
        let sr = 48_000.0;
        let state = Arc::new(AtomicDspState::default());
        let spec = Arc::new(AtomicSpectrum::new());
        let mut engine = DspEngine::new(sr, state.clone(), spec);

        let mut buf = vec![0.0f32; 512 * 2];
        for step in 0..40 {
            let mut p = DspParams::default();
            p.band_gains_db = [if step % 2 == 0 { 15.0 } else { -15.0 }; NUM_EQ_BANDS];
            p.band_q = [if step % 2 == 0 { 0.4 } else { 6.0 }; NUM_EQ_BANDS];
            p.bass_boost_enabled = step % 3 == 0;
            p.bass_boost_freq_hz = 10.0 + (step as f32 * 3.5);
            p.bass_boost_gain_db = 24.0;
            p.stereo_width = if step % 2 == 0 { 2.0 } else { 0.0 };
            p.crossfeed_enabled = true;
            p.channel_balance = if step % 2 == 0 { 1.0 } else { -1.0 };
            state.store(&p);

            for i in 0..512 {
                buf[i * 2] = if i == 10 { f32::NAN } else if i == 20 { f32::INFINITY } else { 0.8 };
                buf[i * 2 + 1] = if i == 15 { f32::NEG_INFINITY } else { -0.8 };
            }
            engine.process_stereo_block(&mut buf);

            for &s in &buf {
                assert!(s.is_finite(), "Engine produced NaN/Inf at step {step}");
                assert!(s.abs() <= 1.0, "Output exceeded 1.0 at step {step}: {s}");
            }
        }
    }

    #[test]
    fn test_fft_analyzer_detects_1khz_peak() {
        let sr = 48_000.0;
        let mut params = DspParams::default();
        params.auto_gain_enabled = false;
        let state = Arc::new(AtomicDspState::new(params));
        let spec = Arc::new(AtomicSpectrum::new());
        let mut engine = DspEngine::new(sr, state, spec.clone());

        let mut buf = vec![0.0f32; 4096 * 2];
        for i in 0..4096 {
            let s = 0.7 * (2.0 * PI * 1000.0 * i as f32 / sr as f32).sin();
            buf[i * 2] = s;
            buf[i * 2 + 1] = s;
        }
        engine.process_stereo_block(&mut buf);

        let frame = spec.read_frame();
        assert_eq!(frame.bins.len(), NUM_FFT_BINS);
        let (max_idx, &max_val) = frame
            .bins
            .iter()
            .enumerate()
            .max_by(|a, b| a.1.partial_cmp(b.1).unwrap())
            .unwrap();
        assert!(max_val > 0.5, "Expected strong 1kHz FFT peak, got {max_val}");
        // 1 kHz sits near bin 34-38 on a 24Hz..19.5kHz log scale across 64 bins
        assert!(
            (30..=42).contains(&max_idx),
            "Expected 1 kHz peak around bin 34..38, got bin {max_idx}"
        );
    }

    #[test]
    fn test_equalizer_apo_export_format() {
        let mut params = DspParams::default();
        params.band_gains_db = [5.0, 4.0, 2.0, 0.0, -1.0, 1.0, 3.0, 4.0, 2.0, 1.0];
        params.bass_boost_enabled = true;
        params.bass_boost_freq_hz = 80.0;
        params.bass_boost_gain_db = 6.0;
        params.channel_balance = 0.25;
        params.stereo_width = 1.2;

        let cfg = export_equalizer_apo_config(&params);
        assert!(cfg.contains("Preamp:"));
        assert!(cfg.contains("Filter: ON LS Fc 80.0 Hz Gain +6.00 dB Q 0.707"));
        assert!(cfg.contains("Filter 1: ON PK Fc 31.25 Hz Gain +5.00 dB Q 1.414"));
        assert!(cfg.contains("Filter 10: ON PK Fc 16000.00 Hz Gain +1.00 dB Q 1.414"));
        assert!(cfg.contains("Channel: L"));
        assert!(cfg.contains("Copy: L="));
    }
}
