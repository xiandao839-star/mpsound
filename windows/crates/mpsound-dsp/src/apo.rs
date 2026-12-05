use crate::params::{DspParams, ISO_BAND_FREQS_HZ, NUM_EQ_BANDS};

/// Generates a deterministic, valid Equalizer APO `config.txt` file matching the active DSP settings.
pub fn export_equalizer_apo_config(params: &DspParams) -> String {
    let p = params.clone().sanitized();
    let mut out = String::with_capacity(1024);

    out.push_str("# MPSound Pro — Exported Equalizer APO Configuration\n");
    out.push_str("# Drop this file into C:\\Program Files\\EqualizerAPO\\config\\config.txt\n");
    out.push_str("# or include it via: Include: mpsound_pro.txt\n\n");

    // Preamp combines loudness makeup gain + optional auto-gain compensation
    let auto_gain_db = if p.auto_gain_enabled {
        estimate_auto_gain_db(&p)
    } else {
        0.0
    };
    let loudness_db = if p.loudness_enabled {
        p.loudness_gain_db
    } else {
        0.0
    };
    let preamp_db = (loudness_db + auto_gain_db).clamp(-18.0, 20.0);
    out.push_str(&format!("Preamp: {:+.2} dB\n", preamp_db));

    // Pre-EQ Low-Shelf Bass Boost
    if p.bass_boost_enabled && p.bass_boost_gain_db.abs() > 0.01 {
        out.push_str(&format!(
            "Filter: ON LS Fc {:.1} Hz Gain {:+.2} dB Q 0.707\n",
            p.bass_boost_freq_hz, p.bass_boost_gain_db
        ));
    } else {
        out.push_str(&format!(
            "Filter: OFF LS Fc {:.1} Hz Gain {:+.2} dB Q 0.707\n",
            p.bass_boost_freq_hz, p.bass_boost_gain_db
        ));
    }

    // 10-Band Peaking EQ
    for i in 0..NUM_EQ_BANDS {
        let state = if p.eq_enabled && !p.bypass { "ON" } else { "OFF" };
        out.push_str(&format!(
            "Filter {}: {} PK Fc {:.2} Hz Gain {:+.2} dB Q {:.3}\n",
            i + 1,
            state,
            ISO_BAND_FREQS_HZ[i],
            p.band_gains_db[i],
            p.band_q[i]
        ));
    }

    // Stereo Channel Balance via Equalizer APO Channel/Preamp directives
    if p.channel_balance.abs() > 0.01 {
        let left_db = if p.channel_balance > 0.0 {
            -20.0 * p.channel_balance
        } else {
            0.0
        };
        let right_db = if p.channel_balance < 0.0 {
            20.0 * p.channel_balance
        } else {
            0.0
        };
        out.push_str("\n# Channel Balance (L/R)\n");
        out.push_str(&format!("Channel: L\nPreamp: {:+.2} dB\n", left_db));
        out.push_str(&format!("Channel: R\nPreamp: {:+.2} dB\n", right_db));
        out.push_str("Channel: all\n");
    }

    // Mid-Side Stereo Width matrix if modified
    if (p.stereo_width - 1.0).abs() > 0.01 {
        let w = p.stereo_width;
        let same = 0.5 * (1.0 + w);
        let cross = 0.5 * (1.0 - w);
        out.push_str("\n# Stereo Width Matrix (Mid-Side)\n");
        out.push_str(&format!("Copy: L={:.4}*L+{:.4}*R R={:.4}*L+{:.4}*R\n", same, cross, cross, same));
    }

    out
}

/// Estimates automatic loudness compensation (dB) to prevent positive EQ boosts from causing clipping
/// or artificial loudness bias.
pub fn estimate_auto_gain_db(params: &DspParams) -> f32 {
    let mut sum_pos_sq = 0.0_f32;
    let mut max_pos = 0.0_f32;

    if params.eq_enabled {
        for &g in &params.band_gains_db {
            if g > 0.0 {
                sum_pos_sq += g * g;
                if g > max_pos {
                    max_pos = g;
                }
            }
        }
    }
    if params.bass_boost_enabled && params.bass_boost_gain_db > 0.0 {
        let bg = params.bass_boost_gain_db * 0.75;
        sum_pos_sq += bg * bg;
        if bg > max_pos {
            max_pos = bg;
        }
    }

    if max_pos <= 0.01 {
        return 0.0;
    }
    let rms_boost = (sum_pos_sq / NUM_EQ_BANDS as f32).sqrt();
    let comp = -(0.55 * max_pos + 0.45 * rms_boost);
    comp.clamp(-18.0, 0.0)
}
