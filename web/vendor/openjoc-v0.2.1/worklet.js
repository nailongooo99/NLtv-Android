const PCM_RATE = 48000;

class CurrentMusicBinauralOutput extends AudioWorkletProcessor {
  constructor() {
    super();
    this.generation = 0;
    this.queue = [];
    this.offset = 0;
    this.played = 0;
    this.reportAt = 0;
    this.running = false;
    this.rate = 1;
    this.eof = false;
    this.port.onmessage = ({ data }) => {
      switch (data.type) {
        case 'reset':
          this.generation = data.generation;
          this.queue = [];
          this.offset = this.played = 0;
          this.eof = this.running = false;
          break;
        case 'queue':
          this.queue.push(...data.chunks);
          this.eof = data.eof;
          break;
        case 'skip':
          this.advance(data.frames - this.played);
          this.report();
          break;
        case 'run':
          this.running = data.value;
          break;
        case 'rate':
          this.rate = data.value;
          break;
      }
    };
  }

  advance(frames) {
    while (frames > 0 && this.queue.length) {
      const remaining = this.queue[0].length / 2 - this.offset;
      const take = Math.min(frames, remaining);
      this.offset += take;
      this.played += take;
      frames -= take;
      if (take === remaining) {
        this.queue.shift();
        this.offset = 0;
      }
    }
  }

  report() {
    this.port.postMessage({
      generation: this.generation, played: this.played, empty: !this.queue.length, eof: this.eof,
    });
    this.reportAt = currentFrame + sampleRate / 5;
  }

  process(_, outputs) {
    if (!this.running) return true;
    const [left, right] = outputs[0];
    const step = PCM_RATE / sampleRate * this.rate;
    for (let i = 0; i < left.length && this.queue.length; i++) {
      const chunk = this.queue[0];
      const frame = Math.floor(this.offset);
      const mix = this.offset - frame;
      const next = frame * 2 + 2 < chunk.length ? chunk : this.queue[1];
      const nextFrame = next === chunk ? frame * 2 + 2 : 0;
      left[i] = chunk[frame * 2] * (1 - mix) + (next?.[nextFrame] ?? chunk[frame * 2]) * mix;
      right[i] = chunk[frame * 2 + 1] * (1 - mix) + (next?.[nextFrame + 1] ?? chunk[frame * 2 + 1]) * mix;
      this.advance(step);
    }
    if (!this.queue.length) {
      this.running = false;
      this.report();
    } else if (currentFrame >= this.reportAt) {
      this.report();
    }
    return true;
  }
}

registerProcessor('cm-binaural-output', CurrentMusicBinauralOutput);
