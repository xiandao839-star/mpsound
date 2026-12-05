import * as THREE from "three";

const NUM_BINS = 64;

/**
 * Three.js 3D Audio Spectrum Studio Visualizer:
 * - Renders 64 real-time FFT bars in a curved studio arc + luminous reactive energy ring + studio floor grid.
 * - Driven strictly by real 64-bin FFT magnitudes from Rust backend (no fake random spikes).
 * - Automatically pauses requestAnimationFrame when window/tab is hidden (visibilitychange).
 * - Supports full Eco Mode GPU bypass that halts WebGL rendering and hides the canvas.
 */
export class StudioVisualizer3D {
  private container: HTMLElement;
  private renderer: THREE.WebGLRenderer;
  private scene: THREE.Scene;
  private camera: THREE.PerspectiveCamera;
  private bars: THREE.Mesh[] = [];
  private caps: THREE.Mesh[] = [];
  private ringMesh: THREE.Mesh;
  private ringMaterial: THREE.MeshBasicMaterial;
  private particles: THREE.Points;

  private targetBins = new Float32Array(NUM_BINS);
  private smoothBins = new Float32Array(NUM_BINS);
  private capHeights = new Float32Array(NUM_BINS);

  private rafId: number | null = null;
  private ecoMode = false;
  private isVisible = document.visibilityState !== "hidden";
  private disposed = false;
  private clock = new THREE.Clock();
  private resizeObserver: ResizeObserver;

  private readonly onVisibilityChange = () => {
    this.isVisible = document.visibilityState !== "hidden";
    if (!this.isVisible) {
      this.stopLoop();
    } else if (!this.ecoMode) {
      this.startLoop();
    }
  };

  constructor(container: HTMLElement) {
    this.container = container;

    this.scene = new THREE.Scene();
    this.scene.fog = new THREE.FogExp2(0x07090f, 0.045);

    const w = Math.max(container.clientWidth, 320);
    const h = Math.max(container.clientHeight, 180);

    this.camera = new THREE.PerspectiveCamera(42, w / h, 0.1, 100);
    this.camera.position.set(0, 4.4, 11.8);
    this.camera.lookAt(0, 1.0, 0);

    this.renderer = new THREE.WebGLRenderer({
      antialias: true,
      alpha: true,
      powerPreference: "high-performance",
    });
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
    this.renderer.setSize(w, h);
    this.renderer.setClearColor(0x07090f, 0);
    this.renderer.domElement.className = "studio-webgl-canvas";
    container.appendChild(this.renderer.domElement);

    // Subtle studio lighting
    const ambient = new THREE.AmbientLight(0x94a3b8, 0.75);
    this.scene.add(ambient);

    const keyLight = new THREE.PointLight(0x22d3ee, 28, 30);
    keyLight.position.set(-5, 6, 6);
    this.scene.add(keyLight);

    const rimLight = new THREE.PointLight(0x818cf8, 24, 30);
    rimLight.position.set(6, 5, 4);
    this.scene.add(rimLight);

    // Horizon grid
    const grid = new THREE.GridHelper(28, 32, 0x1e293b, 0x0f172a);
    grid.position.y = -0.02;
    this.scene.add(grid);

    // Reactive energy ring behind spectrum arc
    const ringGeo = new THREE.TorusGeometry(3.4, 0.045, 16, 96);
    this.ringMaterial = new THREE.MeshBasicMaterial({
      color: 0x22d3ee,
      transparent: true,
      opacity: 0.42,
    });
    this.ringMesh = new THREE.Mesh(ringGeo, this.ringMaterial);
    this.ringMesh.position.set(0, 1.9, -2.2);
    this.scene.add(this.ringMesh);

    // 64 curved 3D spectrum bars + floating peak caps
    const barGeo = new THREE.BoxGeometry(0.14, 1.0, 0.22);
    barGeo.translate(0, 0.5, 0); // pivot at bottom y=0
    const capGeo = new THREE.BoxGeometry(0.145, 0.05, 0.23);

    const cyan = new THREE.Color(0x22d3ee);
    const violet = new THREE.Color(0x818cf8);

    for (let i = 0; i < NUM_BINS; i++) {
      const t = i / (NUM_BINS - 1);
      const col = cyan.clone().lerp(violet, t);
      const barMat = new THREE.MeshStandardMaterial({
        color: col,
        emissive: col,
        emissiveIntensity: 0.42,
        roughness: 0.28,
        metalness: 0.35,
        transparent: true,
        opacity: 0.92,
      });

      const bar = new THREE.Mesh(barGeo, barMat);
      const angle = (t - 0.5) * 1.18;
      const radius = 9.2;
      const x = Math.sin(angle) * radius;
      const z = Math.cos(angle) * radius - radius + 1.2;
      bar.position.set(x, 0, z);
      bar.rotation.y = -angle;
      bar.scale.y = 0.06;
      this.scene.add(bar);
      this.bars.push(bar);

      const capMat = new THREE.MeshBasicMaterial({
        color: 0xf1f5f9,
        transparent: true,
        opacity: 0.78,
      });
      const cap = new THREE.Mesh(capGeo, capMat);
      cap.position.set(x, 0.12, z);
      cap.rotation.y = -angle;
      this.scene.add(cap);
      this.caps.push(cap);
    }

    // Subtle ambient studio particles
    const particleCount = 120;
    const positions = new Float32Array(particleCount * 3);
    for (let i = 0; i < particleCount; i++) {
      positions[i * 3] = (Math.random() - 0.5) * 18;
      positions[i * 3 + 1] = Math.random() * 5.5 + 0.3;
      positions[i * 3 + 2] = (Math.random() - 0.5) * 10 - 1.5;
    }
    const pGeo = new THREE.BufferGeometry();
    pGeo.setAttribute("position", new THREE.BufferAttribute(positions, 3));
    const pMat = new THREE.PointsMaterial({
      color: 0x38bdf8,
      size: 0.06,
      transparent: true,
      opacity: 0.35,
    });
    this.particles = new THREE.Points(pGeo, pMat);
    this.scene.add(this.particles);

    this.resizeObserver = new ResizeObserver(() => this.handleResize());
    this.resizeObserver.observe(container);
    document.addEventListener("visibilitychange", this.onVisibilityChange);

    if (this.isVisible && !this.ecoMode) {
      this.startLoop();
    }
  }

  public updateSpectrum(bins: number[]): void {
    const len = Math.min(bins.length, NUM_BINS);
    for (let i = 0; i < len; i++) {
      const v = Number.isFinite(bins[i]) ? Math.max(0, Math.min(1, bins[i])) : 0;
      this.targetBins[i] = v;
    }
  }

  public setEcoMode(enabled: boolean): void {
    this.ecoMode = enabled;
    this.renderer.domElement.style.display = enabled ? "none" : "block";
    if (enabled) {
      this.stopLoop();
    } else if (this.isVisible) {
      this.handleResize();
      this.startLoop();
    }
  }

  public isEcoMode(): boolean {
    return this.ecoMode;
  }

  private handleResize(): void {
    if (this.disposed || this.ecoMode) return;
    const w = Math.max(this.container.clientWidth, 240);
    const h = Math.max(this.container.clientHeight, 140);
    this.camera.aspect = w / h;
    this.camera.updateProjectionMatrix();
    this.renderer.setSize(w, h);
  }

  private startLoop(): void {
    if (this.rafId !== null || this.disposed || this.ecoMode || !this.isVisible) return;
    this.clock.getDelta();
    const tick = () => {
      if (this.disposed || this.ecoMode || !this.isVisible) {
        this.rafId = null;
        return;
      }
      this.renderFrame();
      this.rafId = requestAnimationFrame(tick);
    };
    this.rafId = requestAnimationFrame(tick);
  }

  private stopLoop(): void {
    if (this.rafId !== null) {
      cancelAnimationFrame(this.rafId);
      this.rafId = null;
    }
  }

  private renderFrame(): void {
    const dt = Math.min(this.clock.getDelta(), 0.05);
    const elapsed = this.clock.elapsedTime;

    let bassEnergy = 0;
    for (let i = 0; i < NUM_BINS; i++) {
      const target = this.targetBins[i];
      const cur = this.smoothBins[i];
      // Fast attack, smooth decay
      const speed = target > cur ? 18.0 : 6.5;
      const next = cur + (target - cur) * Math.min(1, dt * speed);
      this.smoothBins[i] = next < 0.001 ? 0 : next;

      if (i < 10) {
        bassEnergy += this.smoothBins[i];
      }

      const barHeight = 0.06 + this.smoothBins[i] * 3.85;
      const bar = this.bars[i];
      bar.scale.y = barHeight;
      const mat = bar.material as THREE.MeshStandardMaterial;
      mat.emissiveIntensity = 0.25 + this.smoothBins[i] * 1.1;

      // Peak-hold cap drops gracefully
      if (barHeight > this.capHeights[i]) {
        this.capHeights[i] = barHeight;
      } else {
        this.capHeights[i] = Math.max(barHeight, this.capHeights[i] - dt * 1.6);
      }
      this.caps[i].position.y = this.capHeights[i] + 0.08;
    }

    const normBass = bassEnergy / 10.0;
    const ringScale = 1.0 + normBass * 0.22;
    this.ringMesh.scale.set(ringScale, ringScale, 1.0);
    this.ringMesh.rotation.z = elapsed * 0.14;
    this.ringMaterial.opacity = 0.26 + normBass * 0.48;

    this.particles.rotation.y = elapsed * 0.03;
    this.camera.position.x = Math.sin(elapsed * 0.18) * 0.45;
    this.camera.lookAt(0, 1.15, 0);

    this.renderer.render(this.scene, this.camera);
  }

  public dispose(): void {
    this.disposed = true;
    this.stopLoop();
    document.removeEventListener("visibilitychange", this.onVisibilityChange);
    this.resizeObserver.disconnect();

    this.bars.forEach((b) => {
      b.geometry.dispose();
      (b.material as THREE.Material).dispose();
    });
    this.caps.forEach((c) => {
      c.geometry.dispose();
      (c.material as THREE.Material).dispose();
    });
    this.ringMesh.geometry.dispose();
    this.ringMaterial.dispose();
    this.particles.geometry.dispose();
    (this.particles.material as THREE.Material).dispose();
    this.renderer.dispose();
    this.renderer.domElement.remove();
  }
}
