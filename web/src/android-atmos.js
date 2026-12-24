// The Android bridge uses an origin-scoped MessagePort and accepts only Bilibili media tickets.
let channel;
let supported = false;
let sequence = 0;
const sessions = new Map();

export const hasAndroidAtmos = () => !!window.NativeApi?.hasNativeAtmosBridge?.();
export const supportsAndroidAtmos = () => !!channel && supported;

window.addEventListener('message', event => {
  if (location.origin !== 'https://cm.local' || !hasAndroidAtmos() ||
      event.data !== 'cm-native-atmos' || event.ports.length !== 1) return;
  if (channel) channel.close();
  channel = event.ports[0];
  supported = false;
  channel.onmessage = event => {
    let response;
    try { response = JSON.parse(event.data); } catch { return; }
    if (!Array.isArray(response)) return;
    const [id, type, position, duration, buffer] = response;
    if (type === 'capability') supported = position === 1;
    else sessions.get(id)?.update(type, position, duration, buffer);
  };
});

export class AndroidAtmosAudio extends EventTarget {
  constructor(url) {
    super();
    this.src = url;
    this.currentSrc = url;
    this.id = ++sequence;
    this.channel = channel;
    this.paused = true;
    this.ended = false;
    this.seeking = false;
    this.readyState = 0;
    this.error = null;
    this.duration = NaN;
    this.position = 0;
    this.bufferEnd = 0;
    this.level = 1;
    this.silent = false;
    this.rate = 1;
    this.defaultPlaybackRate = 1;
    this.buffered = { length: 0, start: () => 0, end: () => this.bufferEnd };
    this.prepared = new Promise(resolve => { this.finishPrepare = resolve; });
    this.timeout = setTimeout(() => this.update('error', this.position * 1000, 0, 0), 15000);
    sessions.set(this.id, this);
    this.send('prepare', { url });
  }

  send(action, fields) {
    this.channel?.postMessage(JSON.stringify({ id: this.id, action, ...fields }));
  }

  notify(type) { this.dispatchEvent(new Event(type)); }

  settlePrepare(ready) {
    clearTimeout(this.timeout);
    this.finishPrepare(ready);
  }

  update(type, positionMs, durationMs, percent) {
    if (type !== 'progress' || !this.seeking) this.position = positionMs / 1000;
    if (durationMs > 0) this.duration = durationMs / 1000;
    if (Number.isFinite(this.duration)) {
      this.bufferEnd = this.duration * percent / 100;
      this.buffered.length = this.bufferEnd > 0 ? 1 : 0;
    }

    switch (type) {
      case 'ready':
        this.readyState = 4;
        this.settlePrepare(true);
        this.notify('loadedmetadata');
        this.notify('loadeddata');
        this.notify('canplay');
        return;
      case 'playing':
        if (this.paused) {
          this.paused = false;
          this.ended = false;
          this.notify('play');
        }
        break;
      case 'pause':
        this.paused = true;
        break;
      case 'seeked':
        this.seeking = false;
        break;
      case 'ended':
        this.paused = this.ended = true;
        break;
      case 'error':
        if (this.error) return;
        this.error = { code: 3 };
        this.paused = true;
        this.settlePrepare(false);
        this.send('release');
        sessions.delete(this.id);
        break;
    }
    this.notify(type);
  }

  get currentTime() { return this.position; }
  set currentTime(seconds) {
    if (!Number.isFinite(seconds) || this.error) return;
    this.position = Math.max(0, seconds);
    this.seeking = true;
    this.ended = false;
    this.send('seek', { position: Math.round(this.position * 1000) });
  }

  get volume() { return this.level; }
  set volume(value) { this.level = value; this.applySettings(); }
  get muted() { return this.silent; }
  set muted(value) { this.silent = value; this.applySettings(); }
  get playbackRate() { return this.rate; }
  set playbackRate(value) {
    if (this.rate === value) return;
    this.rate = value;
    this.applySettings();
    this.notify('ratechange');
  }

  applySettings() {
    this.send('settings', { volume: this.silent ? 0 : this.level, speed: this.rate });
  }

  play() {
    if (this.error) return Promise.reject(new Error('Android 杜比解码失败'));
    if (this.ended) this.currentTime = 0;
    this.send('play');
    return Promise.resolve();
  }

  pause() { this.send('pause'); }

  dispose() {
    this.settlePrepare(false);
    sessions.delete(this.id);
    this.send('release');
    this.channel = null;
  }
}
