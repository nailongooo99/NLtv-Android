// Web-only playback of the JOC track rendered through OpenJOC's binaural output.
const RATE = 48000;
const PREROLL = 4 * RATE;
const LOOKAHEAD = 10 * RATE;
const assets = 'openjoc-v0.2.1/';

export function supportsBinauralAudio() {
  return !window.NativeApi && window.isSecureContext && !!window.WebAssembly && !!window.Worker &&
    !!window.AudioWorkletNode && !!window.AudioContext && 'audioWorklet' in AudioContext.prototype;
}

export class BinauralAudio extends EventTarget {
  paused = true;
  ended = false;
  seeking = false;
  readyState = 0;
  duration = NaN;
  defaultPlaybackRate = 1;
  error = null;
  generation = 0;
  origin = 0;
  played = 0;
  received = 0;
  eof = false;
  busy = false;
  rendering = false;
  disposed = false;
  _volume = 1;
  _muted = false;
  _rate = 1;
  playRequest = 0;

  constructor() {
    super();
    const context = this.context = new AudioContext({ latencyHint: 'playback' });
    this.gain = context.createGain();
    this.gain.connect(context.destination);
    // The caller creates the context in the synchronous audio quality click handler.
    this.unlocked = context.resume();
    this.unlocked.catch(() => {});
    this.prepared = new Promise(resolve => { this.finishPrepare = resolve; });
  }

  prepare(url, position) {
    this.src = url;
    this.timer = setTimeout(() => this.fail(), 35000);
    this.loadDecoder(position).catch(() => this.fail());
    return this.prepared;
  }

  async loadDecoder(position) {
    const folder = new URL(assets, document.baseURI);
    await this.context.audioWorklet.addModule(new URL('worklet.js', folder));
    if (this.disposed || this.error) return;
    this.output = new AudioWorkletNode(this.context, 'cm-binaural-output', {
      numberOfInputs: 0, outputChannelCount: [2],
    });
    this.output.connect(this.gain);
    this.output.port.onmessage = ({ data }) => this.onOutput(data);
    this.output.onprocessorerror = () => this.fail();
    this.worker = new Worker(new URL('worker.js', folder), { type: 'module' });
    this.worker.onmessage = ({ data }) => this.onDecode(data);
    this.worker.onerror = () => this.fail();
    this.reset(position, 'open');
  }

  reset(position, type) {
    this.origin = position;
    this.played = this.received = 0;
    this.eof = this.ended = this.rendering = false;
    this.busy = true;
    this.generation++;
    this.send({ type: 'reset', generation: this.generation });
    this.worker.postMessage({ type, url: this.src, position, generation: this.generation });
    if (!this.paused) this.notify('waiting');
  }

  onDecode(data) {
    if (data.generation !== this.generation || this.error || this.disposed) return;
    if (data.error) { this.fail(); return; }
    this.busy = false;
    this.origin = data.position;
    this.duration = data.duration;
    this.eof = data.eof;
    const chunks = data.chunks;
    this.received += chunks.reduce((sum, chunk) => sum + chunk.length / 2, 0);
    this.output.port.postMessage({ type: 'queue', chunks, eof: this.eof }, chunks.map(chunk => chunk.buffer));
    if (this.eof && this.received === 0) { this.fail(); return; }
    if (this.eof && this.received === this.played && !this.rendering && !this.paused) {
      this.finishPlayback();
      return;
    }
    if (this.received - this.played >= PREROLL || this.eof) {
      if (!this.readyState) {
        this.readyState = 4;
        this.unlocked.then(() => {
          clearTimeout(this.timer);
          this.finishPrepare(true);
        }, () => this.fail());
      }
      if (this.seeking) {
        this.seeking = false;
        this.notify('seeked');
        this.notify('timeupdate');
      }
      this.runOutput();
    }
    this.notify('progress');
    this.pump();
  }

  onOutput(data) {
    if (data.generation !== this.generation || this.error || this.disposed) return;
    if (data.played > this.played) {
      this.played = data.played;
      this.notify('timeupdate');
    }
    if (data.empty && data.played >= this.received) {
      this.rendering = false;
      if (data.eof) {
        this.finishPlayback();
        return;
      }
      if (!this.paused) this.notify('waiting');
    } else if (data.empty) {
      // More PCM was already posted while the worklet reported an empty queue.
      this.rendering = false;
      this.runOutput();
    }
    this.pump();
  }

  finishPlayback() {
    this.ended = this.paused = true;
    this.notify('ended');
  }

  pump() {
    if (this.eof || this.busy || this.error || this.disposed || this.received - this.played >= LOOKAHEAD) return;
    this.busy = true;
    this.worker.postMessage({ type: 'next', generation: this.generation });
  }

  runOutput() {
    if (this.paused || this.rendering || this.seeking || this.error || this.disposed) return;
    const available = this.received - this.played;
    if (available < PREROLL && !(this.eof && available > 0)) return;
    this.rendering = true;
    this.send({ type: 'run', value: true });
    this.notify('playing');
  }

  send(message) { this.output?.port.postMessage(message); }
  notify(type) { this.dispatchEvent(new Event(type)); }

  get currentTime() { return Math.min(this.duration || Infinity, this.origin + this.played / RATE); }
  set currentTime(seconds) {
    if (!this.worker || this.error || !Number.isFinite(seconds)) return;
    this.notify('seeking');
    this.seeking = true;
    this.reset(Math.max(0, Math.min(seconds, this.duration)), 'seek');
  }

  // Align the prepared stream to the point AAC reached during setup.
  align(seconds) {
    const frames = Math.round((seconds - this.origin) * RATE);
    if (frames >= 0 && frames < this.received && (this.eof || this.received - frames >= RATE / 2)) {
      this.played = frames;
      this.send({ type: 'skip', frames });
      this.pump();
    } else {
      this.currentTime = seconds;
    }
  }

  get buffered() {
    const start = this.origin;
    const end = Math.min(this.duration, start + this.received / RATE);
    return { length: end > start ? 1 : 0, start: () => start, end: () => end };
  }

  get volume() { return this._volume; }
  set volume(value) { this._volume = value; this.gain.gain.value = this.muted ? 0 : value; }
  get muted() { return this._muted; }
  set muted(value) { this._muted = value; this.volume = this._volume; }
  get playbackRate() { return this._rate; }
  set playbackRate(value) {
    this._rate = value;
    this.send({ type: 'rate', value });
    this.notify('ratechange');
  }

  async play() {
    if (this.error || this.disposed) throw new Error('OpenJOC playback unavailable');
    const request = ++this.playRequest;
    await this.context.resume();
    if (!this.paused || this.disposed || this.error || request !== this.playRequest) return;
    if (this.ended) this.currentTime = 0;
    this.paused = false;
    this.notify('play');
    this.runOutput();
    if (!this.rendering) this.notify('waiting');
  }

  pause() {
    this.playRequest++;
    if (this.paused) return;
    this.paused = true;
    this.rendering = false;
    this.send({ type: 'run', value: false });
    this.notify('pause');
  }

  fail() {
    if (this.error || this.disposed) return;
    clearTimeout(this.timer);
    this.error = { code: 3 };
    this.finishPrepare(false);
    this.worker?.terminate();
    this.send({ type: 'run', value: false });
    this.notify('error');
  }

  dispose() {
    this.disposed = true;
    clearTimeout(this.timer);
    this.finishPrepare(false);
    this.worker?.terminate();
    this.output?.port.close();
    this.output?.disconnect();
    this.context.close().catch(() => {});
  }
}
