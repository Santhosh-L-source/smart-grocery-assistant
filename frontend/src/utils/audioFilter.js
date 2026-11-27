// Background Noise Reducer & Speech Enhancement utility using Web Audio API + MediaStream constraints

export class BackgroundNoiseReducer {
  constructor() {
    this.audioContext = null;
    this.mediaStream = null;
    this.analyser = null;
  }

  async start() {
    try {
      // 1. Request microphone with browser DSP hardware noise suppression
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          noiseSuppression: true,
          echoCancellation: true,
          autoGainControl: true,
        },
      });
      this.mediaStream = stream;

      // 2. Set up Web Audio API bandpass filter (150Hz - 3400Hz human voice range)
      const AudioCtx = window.AudioContext || window.webkitAudioContext;
      if (AudioCtx) {
        this.audioContext = new AudioCtx();
        const source = this.audioContext.createMediaStreamSource(stream);

        // High-pass filter: cut low frequency room rumble, AC hum (< 150Hz)
        const highPass = this.audioContext.createBiquadFilter();
        highPass.type = 'highpass';
        highPass.frequency.value = 150;

        // Low-pass filter: cut high frequency hiss & mechanical noise (> 3500Hz)
        const lowPass = this.audioContext.createBiquadFilter();
        lowPass.type = 'lowpass';
        lowPass.frequency.value = 3500;

        // Analyser for sound activity detection
        this.analyser = this.audioContext.createAnalyser();
        this.analyser.fftSize = 256;

        source.connect(highPass);
        highPass.connect(lowPass);
        lowPass.connect(this.analyser);
      }

      return { success: true, stream };
    } catch (err) {
      console.warn('Microphone background noise reducer init:', err);
      return { success: false, error: err };
    }
  }

  stop() {
    if (this.mediaStream) {
      this.mediaStream.getTracks().forEach((track) => track.stop());
      this.mediaStream = null;
    }
    if (this.audioContext && this.audioContext.state !== 'closed') {
      this.audioContext.close().catch(() => {});
      this.audioContext = null;
    }
  }
}
