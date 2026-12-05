use std::f64::consts::PI;

/// RBJ Audio EQ Cookbook normalized biquad coefficients computed in f64 precision.
#[derive(Debug, Clone, Copy)]
pub struct BiquadCoeffs {
    pub b0: f64,
    pub b1: f64,
    pub b2: f64,
    pub a1: f64,
    pub a2: f64,
}

impl BiquadCoeffs {
    pub const fn identity() -> Self {
        Self {
            b0: 1.0,
            b1: 0.0,
            b2: 0.0,
            a1: 0.0,
            a2: 0.0,
        }
    }

    /// Peaking EQ filter (RBJ Audio EQ Cookbook).
    pub fn peaking_eq(sample_rate: f64, freq_hz: f64, q: f64, gain_db: f64) -> Self {
        if gain_db.abs() < 1e-4 || sample_rate <= 0.0 {
            return Self::identity();
        }
        let nyquist = sample_rate * 0.49;
        let f0 = freq_hz.clamp(10.0, nyquist);
        let q_clamped = q.clamp(0.25, 12.0);
        let a = 10.0_f64.powf(gain_db / 40.0);
        let w0 = 2.0 * PI * f0 / sample_rate;
        let cos_w0 = w0.cos();
        let alpha = w0.sin() / (2.0 * q_clamped);

        let b0 = 1.0 + alpha * a;
        let b1 = -2.0 * cos_w0;
        let b2 = 1.0 - alpha * a;
        let a0 = 1.0 + alpha / a;
        let a1 = -2.0 * cos_w0;
        let a2 = 1.0 - alpha / a;

        Self {
            b0: b0 / a0,
            b1: b1 / a0,
            b2: b2 / a0,
            a1: a1 / a0,
            a2: a2 / a0,
        }
    }

    /// Low-Shelf filter (RBJ Audio EQ Cookbook) used for Bass Boost.
    pub fn low_shelf(sample_rate: f64, freq_hz: f64, q: f64, gain_db: f64) -> Self {
        if gain_db.abs() < 1e-4 || sample_rate <= 0.0 {
            return Self::identity();
        }
        let nyquist = sample_rate * 0.49;
        let f0 = freq_hz.clamp(10.0, nyquist);
        let q_clamped = q.clamp(0.3, 4.0);
        let a = 10.0_f64.powf(gain_db / 40.0);
        let w0 = 2.0 * PI * f0 / sample_rate;
        let cos_w0 = w0.cos();
        let sin_w0 = w0.sin();
        let alpha = sin_w0 / (2.0 * q_clamped);
        let two_sqrt_a_alpha = 2.0 * a.sqrt() * alpha;

        let b0 = a * ((a + 1.0) - (a - 1.0) * cos_w0 + two_sqrt_a_alpha);
        let b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cos_w0);
        let b2 = a * ((a + 1.0) - (a - 1.0) * cos_w0 - two_sqrt_a_alpha);
        let a0 = (a + 1.0) + (a - 1.0) * cos_w0 + two_sqrt_a_alpha;
        let a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cos_w0);
        let a2 = (a + 1.0) + (a - 1.0) * cos_w0 - two_sqrt_a_alpha;

        Self {
            b0: b0 / a0,
            b1: b1 / a0,
            b2: b2 / a0,
            a1: a1 / a0,
            a2: a2 / a0,
        }
    }

    /// 2nd-order Low-Pass filter (RBJ Audio EQ Cookbook) used for headphone crossfeed.
    pub fn low_pass(sample_rate: f64, freq_hz: f64, q: f64) -> Self {
        if sample_rate <= 0.0 {
            return Self::identity();
        }
        let nyquist = sample_rate * 0.49;
        let f0 = freq_hz.clamp(20.0, nyquist);
        let q_clamped = q.clamp(0.3, 4.0);
        let w0 = 2.0 * PI * f0 / sample_rate;
        let cos_w0 = w0.cos();
        let alpha = w0.sin() / (2.0 * q_clamped);

        let b0 = (1.0 - cos_w0) * 0.5;
        let b1 = 1.0 - cos_w0;
        let b2 = (1.0 - cos_w0) * 0.5;
        let a0 = 1.0 + alpha;
        let a1 = -2.0 * cos_w0;
        let a2 = 1.0 - alpha;

        Self {
            b0: b0 / a0,
            b1: b1 / a0,
            b2: b2 / a0,
            a1: a1 / a0,
            a2: a2 / a0,
        }
    }

    /// Exact analytical magnitude response |H(e^{jw})| in dB at `freq_hz`.
    pub fn magnitude_db(&self, freq_hz: f64, sample_rate: f64) -> f64 {
        let w = 2.0 * PI * freq_hz / sample_rate;
        let cos_w = w.cos();
        let sin_w = w.sin();
        let cos_2w = (2.0 * w).cos();
        let sin_2w = (2.0 * w).sin();

        let num_re = self.b0 + self.b1 * cos_w + self.b2 * cos_2w;
        let num_im = -(self.b1 * sin_w + self.b2 * sin_2w);
        let den_re = 1.0 + self.a1 * cos_w + self.a2 * cos_2w;
        let den_im = -(self.a1 * sin_w + self.a2 * sin_2w);

        let num_sq = num_re * num_re + num_im * num_im;
        let den_sq = (den_re * den_re + den_im * den_im).max(1e-30);
        10.0 * (num_sq / den_sq).max(1e-30).log10()
    }
}

/// Stereo Direct Form II Transposed biquad filter (f64 state for low-frequency precision, f32 I/O).
#[derive(Debug, Clone)]
pub struct StereoBiquad {
    coeffs: BiquadCoeffs,
    z1_l: f64,
    z2_l: f64,
    z1_r: f64,
    z2_r: f64,
}

impl StereoBiquad {
    pub fn new(coeffs: BiquadCoeffs) -> Self {
        Self {
            coeffs,
            z1_l: 0.0,
            z2_l: 0.0,
            z1_r: 0.0,
            z2_r: 0.0,
        }
    }

    pub fn set_coeffs(&mut self, coeffs: BiquadCoeffs) {
        self.coeffs = coeffs;
    }

    pub fn coeffs(&self) -> BiquadCoeffs {
        self.coeffs
    }

    pub fn reset(&mut self) {
        self.z1_l = 0.0;
        self.z2_l = 0.0;
        self.z1_r = 0.0;
        self.z2_r = 0.0;
    }

    #[inline(always)]
    pub fn process_frame(&mut self, left: f32, right: f32) -> (f32, f32) {
        let c = self.coeffs;

        let xl = left as f64;
        let yl = c.b0 * xl + self.z1_l;
        self.z1_l = flush_denormal(c.b1 * xl - c.a1 * yl + self.z2_l);
        self.z2_l = flush_denormal(c.b2 * xl - c.a2 * yl);

        let xr = right as f64;
        let yr = c.b0 * xr + self.z1_r;
        self.z1_r = flush_denormal(c.b1 * xr - c.a1 * yr + self.z2_r);
        self.z2_r = flush_denormal(c.b2 * xr - c.a2 * yr);

        (yl as f32, yr as f32)
    }
}

#[inline(always)]
fn flush_denormal(v: f64) -> f64 {
    if v.abs() < 1e-24 {
        0.0
    } else {
        v
    }
}
