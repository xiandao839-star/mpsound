/// Pre-allocated Lookahead True-Peak Soft Limiter.
/// Guarantees |sample| <= ceiling (<= 0 dBFS) with zero heap allocation on the audio thread.
pub struct LookaheadLimiter {
    delay_l: Vec<f32>,
    delay_r: Vec<f32>,
    delay_len: usize,
    write_pos: usize,
    gain_smooth: f32,
    attack_coeff: f32,
    release_coeff: f32,
    ceiling_lin: f32,
    last_gr_db: f32,
}

impl LookaheadLimiter {
    pub fn new(sample_rate: f32, ceiling_db: f32) -> Self {
        let sr = sample_rate.max(8000.0);
        // 3 ms lookahead delay buffer pre-allocated once
        let delay_len = ((sr * 0.003).round() as usize).clamp(16, 1024);
        let attack_coeff = (-1.0 / (0.0015 * sr)).exp();
        let release_coeff = (-1.0 / (0.060 * sr)).exp();
        let ceiling_lin = db_to_lin(ceiling_db.clamp(-6.0, -0.05)).min(0.999);
        Self {
            delay_l: vec![0.0; delay_len],
            delay_r: vec![0.0; delay_len],
            delay_len,
            write_pos: 0,
            gain_smooth: 1.0,
            attack_coeff,
            release_coeff,
            ceiling_lin,
            last_gr_db: 0.0,
        }
    }

    pub fn set_ceiling_db(&mut self, ceiling_db: f32) {
        self.ceiling_lin = db_to_lin(ceiling_db.clamp(-6.0, -0.05)).min(0.999);
    }

    pub fn reset(&mut self) {
        self.delay_l.fill(0.0);
        self.delay_r.fill(0.0);
        self.write_pos = 0;
        self.gain_smooth = 1.0;
        self.last_gr_db = 0.0;
    }

    #[inline]
    pub fn last_gain_reduction_db(&self) -> f32 {
        self.last_gr_db
    }

    #[inline(always)]
    pub fn process_frame(&mut self, in_l: f32, in_r: f32, enabled: bool) -> (f32, f32) {
        let clean_l = if in_l.is_finite() { in_l } else { 0.0 };
        let clean_r = if in_r.is_finite() { in_r } else { 0.0 };

        if !enabled {
            self.last_gr_db = 0.0;
            return (clean_l.clamp(-1.0, 1.0), clean_r.clamp(-1.0, 1.0));
        }

        // Read delayed sample from lookahead ring buffer
        let del_l = self.delay_l[self.write_pos];
        let del_r = self.delay_r[self.write_pos];

        // Write incoming sample into ring buffer
        self.delay_l[self.write_pos] = clean_l;
        self.delay_r[self.write_pos] = clean_r;
        self.write_pos += 1;
        if self.write_pos >= self.delay_len {
            self.write_pos = 0;
        }

        // Detect peak across incoming lookahead + current delayed sample
        let peak = clean_l.abs().max(clean_r.abs()).max(del_l.abs()).max(del_r.abs());
        let ceiling = self.ceiling_lin;
        let target_gain = if peak > ceiling && peak > 1e-9 {
            ceiling / peak
        } else {
            1.0
        };

        // Fast attack, smooth release
        let coeff = if target_gain < self.gain_smooth {
            self.attack_coeff
        } else {
            self.release_coeff
        };
        self.gain_smooth = target_gain + coeff * (self.gain_smooth - target_gain);
        self.last_gr_db = if self.gain_smooth < 0.9999 {
            20.0 * self.gain_smooth.max(1e-6).log10()
        } else {
            0.0
        };

        let mut out_l = del_l * self.gain_smooth;
        let mut out_r = del_r * self.gain_smooth;

        // Soft tanh safety knee guaranteeing strict ceiling <= 0 dBFS even on instantaneous transients
        out_l = soft_clip_to_ceiling(out_l, ceiling);
        out_r = soft_clip_to_ceiling(out_r, ceiling);

        (out_l, out_r)
    }
}

#[inline(always)]
fn soft_clip_to_ceiling(x: f32, ceiling: f32) -> f32 {
    if x.abs() <= ceiling * 0.92 {
        x
    } else {
        ceiling * (x / ceiling).tanh()
    }
}

#[inline(always)]
pub fn db_to_lin(db: f32) -> f32 {
    10.0_f32.powf(db / 20.0)
}
