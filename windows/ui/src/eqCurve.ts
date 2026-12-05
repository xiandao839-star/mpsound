import { ISO_BANDS_HZ, ISO_BAND_LABELS, type DspParams } from "./types";

interface Biquad {
  b0: number;
  b1: number;
  b2: number;
  a1: number;
  a2: number;
}

function peakingCoeffs(fs: number, f0: number, q: number, gainDb: number): Biquad {
  if (Math.abs(gainDb) < 1e-4) return { b0: 1, b1: 0, b2: 0, a1: 0, a2: 0 };
  const A = Math.pow(10, gainDb / 40);
  const w0 = (2 * Math.PI * f0) / fs;
  const cosW0 = Math.cos(w0);
  const alpha = Math.sin(w0) / (2 * Math.max(0.25, q));
  const b0 = 1 + alpha * A;
  const b1 = -2 * cosW0;
  const b2 = 1 - alpha * A;
  const a0 = 1 + alpha / A;
  const a1 = -2 * cosW0;
  const a2 = 1 - alpha / A;
  return { b0: b0 / a0, b1: b1 / a0, b2: b2 / a0, a1: a1 / a0, a2: a2 / a0 };
}

function lowShelfCoeffs(fs: number, f0: number, q: number, gainDb: number): Biquad {
  if (Math.abs(gainDb) < 1e-4) return { b0: 1, b1: 0, b2: 0, a1: 0, a2: 0 };
  const A = Math.pow(10, gainDb / 40);
  const w0 = (2 * Math.PI * f0) / fs;
  const cosW0 = Math.cos(w0);
  const alpha = Math.sin(w0) / (2 * q);
  const twoSqrtAAlpha = 2 * Math.sqrt(A) * alpha;
  const b0 = A * (A + 1 - (A - 1) * cosW0 + twoSqrtAAlpha);
  const b1 = 2 * A * (A - 1 - (A + 1) * cosW0);
  const b2 = A * (A + 1 - (A - 1) * cosW0 - twoSqrtAAlpha);
  const a0 = A + 1 + (A - 1) * cosW0 + twoSqrtAAlpha;
  const a1 = -2 * (A - 1 + (A + 1) * cosW0);
  const a2 = A + 1 + (A - 1) * cosW0 - twoSqrtAAlpha;
  return { b0: b0 / a0, b1: b1 / a0, b2: b2 / a0, a1: a1 / a0, a2: a2 / a0 };
}

function magnitudeDb(c: Biquad, freqHz: number, fs: number): number {
  const w = (2 * Math.PI * freqHz) / fs;
  const cw = Math.cos(w);
  const sw = Math.sin(w);
  const c2w = Math.cos(2 * w);
  const s2w = Math.sin(2 * w);
  const numRe = c.b0 + c.b1 * cw + c.b2 * c2w;
  const numIm = -(c.b1 * sw + c.b2 * s2w);
  const denRe = 1 + c.a1 * cw + c.a2 * c2w;
  const denIm = -(c.a1 * sw + c.a2 * s2w);
  const numSq = numRe * numRe + numIm * numIm;
  const denSq = Math.max(1e-30, denRe * denRe + denIm * denIm);
  return 10 * Math.log10(Math.max(1e-30, numSq / denSq));
}

/**
 * Renders the exact combined RBJ Biquad Frequency Response Curve (20 Hz .. 20 kHz, ±18 dB)
 * on a HiDPI 2D canvas.
 */
export function drawEqResponseCurve(
  canvas: HTMLCanvasElement,
  params: DspParams,
  sampleRate = 48000
): void {
  const rect = canvas.getBoundingClientRect();
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  const w = Math.max(rect.width, 280);
  const h = Math.max(rect.height, 120);
  if (canvas.width !== Math.round(w * dpr) || canvas.height !== Math.round(h * dpr)) {
    canvas.width = Math.round(w * dpr);
    canvas.height = Math.round(h * dpr);
  }

  const ctx = canvas.getContext("2d");
  if (!ctx) return;

  ctx.save();
  ctx.scale(dpr, dpr);
  ctx.clearRect(0, 0, w, h);

  const padL = 34;
  const padR = 14;
  const padT = 14;
  const padB = 22;
  const plotW = w - padL - padR;
  const plotH = h - padT - padB;
  const midY = padT + plotH / 2;
  const maxDb = 18;

  const minLog = Math.log(20);
  const maxLog = Math.log(20000);
  const freqToX = (f: number) => padL + ((Math.log(f) - minLog) / (maxLog - minLog)) * plotW;
  const dbToY = (db: number) => midY - (Math.max(-maxDb, Math.min(maxDb, db)) / maxDb) * (plotH / 2);

  // Horizontal dB gridlines
  ctx.font = "10px ui-monospace, SFMono-Regular, Menlo, monospace";
  ctx.textAlign = "right";
  ctx.textBaseline = "middle";
  for (const db of [-12, -6, 0, 6, 12]) {
    const y = dbToY(db);
    ctx.strokeStyle = db === 0 ? "rgba(148,163,184,0.34)" : "rgba(148,163,184,0.12)";
    ctx.lineWidth = db === 0 ? 1.25 : 1;
    ctx.beginPath();
    ctx.moveTo(padL, y);
    ctx.lineTo(w - padR, y);
    ctx.stroke();

    ctx.fillStyle = "rgba(148,163,184,0.75)";
    ctx.fillText(db > 0 ? `+${db}` : `${db}`, padL - 6, y);
  }

  // Vertical frequency gridlines
  ctx.textAlign = "center";
  ctx.textBaseline = "top";
  ISO_BANDS_HZ.forEach((hz, idx) => {
    const x = freqToX(hz);
    ctx.strokeStyle = "rgba(148,163,184,0.09)";
    ctx.lineWidth = 1;
    ctx.beginPath();
    ctx.moveTo(x, padT);
    ctx.lineTo(x, padT + plotH);
    ctx.stroke();

    ctx.fillStyle = "rgba(148,163,184,0.68)";
    ctx.fillText(ISO_BAND_LABELS[idx], x, padT + plotH + 6);
  });

  // Precompute active biquads
  const activeFilters: Biquad[] = [];
  if (!params.bypass) {
    if (params.bassBoostEnabled && Math.abs(params.bassBoostGainDb) > 1e-3) {
      activeFilters.push(lowShelfCoeffs(sampleRate, params.bassBoostFreqHz, 0.707, params.bassBoostGainDb));
    }
    if (params.eqEnabled) {
      for (let i = 0; i < ISO_BANDS_HZ.length; i++) {
        if (Math.abs(params.bandGainsDb[i]) > 1e-3) {
          activeFilters.push(peakingCoeffs(sampleRate, ISO_BANDS_HZ[i], params.bandQ[i], params.bandGainsDb[i]));
        }
      }
    }
  }

  // Draw response curve
  const samples = 180;
  const pts: Array<{ x: number; y: number }> = [];
  for (let i = 0; i <= samples; i++) {
    const t = i / samples;
    const f = Math.exp(minLog + t * (maxLog - minLog));
    let totalDb = 0;
    for (const flt of activeFilters) {
      totalDb += magnitudeDb(flt, f, sampleRate);
    }
    pts.push({ x: padL + t * plotW, y: dbToY(totalDb) });
  }

  const strokeColor = params.bypass ? "#64748B" : "#22D3EE";

  // Gradient fill under curve to 0 dB line
  const grad = ctx.createLinearGradient(0, padT, 0, padT + plotH);
  grad.addColorStop(0, params.bypass ? "rgba(100,116,139,0.16)" : "rgba(34,211,238,0.28)");
  grad.addColorStop(0.5, "rgba(129,140,248,0.06)");
  grad.addColorStop(1, params.bypass ? "rgba(100,116,139,0.12)" : "rgba(129,140,248,0.22)");

  ctx.beginPath();
  ctx.moveTo(pts[0].x, midY);
  for (const pt of pts) {
    ctx.lineTo(pt.x, pt.y);
  }
  ctx.lineTo(pts[pts.length - 1].x, midY);
  ctx.closePath();
  ctx.fillStyle = grad;
  ctx.fill();

  ctx.beginPath();
  pts.forEach((pt, idx) => {
    if (idx === 0) ctx.moveTo(pt.x, pt.y);
    else ctx.lineTo(pt.x, pt.y);
  });
  ctx.strokeStyle = strokeColor;
  ctx.lineWidth = 2.2;
  ctx.stroke();

  // Draw 10 band handle dots on the curve
  if (!params.bypass && params.eqEnabled) {
    ISO_BANDS_HZ.forEach((hz, idx) => {
      let totalDb = 0;
      for (const flt of activeFilters) {
        totalDb += magnitudeDb(flt, hz, sampleRate);
      }
      const x = freqToX(hz);
      const y = dbToY(totalDb);
      ctx.beginPath();
      ctx.arc(x, y, 3.6, 0, Math.PI * 2);
      ctx.fillStyle = params.bandGainsDb[idx] >= 0 ? "#22D3EE" : "#818CF8";
      ctx.fill();
      ctx.strokeStyle = "#07090F";
      ctx.lineWidth = 1.4;
      ctx.stroke();
    });
  }

  ctx.restore();
}
