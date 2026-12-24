import { parseCmafInitSegment, parseCmafSegmentIndex, parseCmafFragment } from './cmaf-transport.js';
import { loadOpenJocWasm } from './wasm-bindings.js';

const RATE = 48000;
const MAX_RANGE = 4 * 1024 * 1024;
let url, decoder, init, index, totalBytes, duration, fragment, target, firstPacket, verified;
let controller, batch, pending;
let packets = [], packet = 0;
let generation = 0;
let task = Promise.resolve();

async function readRange(start, end, signal) {
  if (end < start || end - start + 1 > MAX_RANGE) throw new Error('Invalid CMAF range');
  const response = await fetch(url, {
    headers: { Range: `bytes=${start}-${end}` },
    credentials: 'omit', redirect: 'error', referrerPolicy: 'no-referrer', signal,
  });
  try {
    const span = /^bytes (\d+)-(\d+)\/(\d+)$/.exec(response.headers.get('Content-Range') || '');
    const size = Number(span?.[3]);
    if (response.status !== 206 || !span || size > 128 * 1024 * 1024 ||
        Number(span[1]) !== start || Number(span[2]) !== Math.min(end, size - 1) ||
        (totalBytes && size !== totalBytes)) throw new Error('Invalid CMAF range response');
    const bytes = new Uint8Array(await response.arrayBuffer());
    if (bytes.length !== Number(span[2]) - start + 1) throw new Error('Incomplete CMAF range');
    totalBytes = size;
    return bytes;
  } finally {
    if (!response.bodyUsed) await response.body?.cancel();
  }
}

async function open(source, signal) {
  url = source;
  const bytes = await readRange(0, 65535, signal);
  init = parseCmafInitSegment(bytes);
  index = parseCmafSegmentIndex(bytes);
  if (init.isEncrypted || init.sampleEntry !== 'ec-3' || !init.hasDecoderConfig ||
      init.timescale !== RATE || index.timescale !== RATE ||
      !index.references.length || index.references.at(-1).byteRangeEnd >= totalBytes) {
    throw new Error('Unsupported CMAF audio track');
  }
  const last = index.references.at(-1);
  duration = last.ptsSamples + last.durationSamples - index.earliestPresentationTime;
  decoder = await loadOpenJocWasm(new URL('wasm/openjoc_wasm.wasm', import.meta.url), {
    renderer: 'binaural',
  }, { signal });
}

function fetchBatch(at, signal) {
  const references = index.references;
  const first = references[at];
  if (!first) return null;
  let last = at;
  // Adjacent CMAF fragments share a Range request to amortize CDN latency.
  while (last + 1 < references.length &&
         references[last].ptsSamples + references[last].durationSamples - first.ptsSamples < 8 * RATE &&
         references[last + 1].byteRangeEnd - first.byteRangeStart < MAX_RANGE) {
    last++;
  }
  const start = first.byteRangeStart;
  return readRange(start, references[last].byteRangeEnd, signal)
    .then(bytes => ({ start, last, bytes }), error => ({ error }));
}

function seek(seconds, signal) {
  decoder.reset();
  const origin = index.earliestPresentationTime;
  target = origin + Math.min(duration - 1, Math.max(0, Math.round(seconds * RATE)));
  // Decode the frames before the seek point to rebuild the renderer's state.
  const before = target - Math.round(.16 * RATE);
  fragment = index.references.findIndex(ref => ref.ptsSamples + ref.durationSamples > before);
  firstPacket = true;
  batch = null;
  packets = [];
  packet = 0;
  pending = fetchBatch(fragment, signal);
}

async function decodeNext(signal) {
  const chunks = [];
  let frames = 0;
  function collect(status) {
    if (status === -1) throw new Error(decoder.errorDetail() || 'OpenJOC decode failed');
    for (let output; (output = decoder.receivePcm());) {
      if (!verified) {
        const info = decoder.status();
        if (!info.objectCount || info.sampleRate !== RATE || info.outputChannels !== 2 ||
            info.renderer !== 'binaural') throw new Error('No supported JOC objects');
        verified = info.objectCount;
      }
      if (output.ptsSamples === null) throw new Error('CMAF output has no timestamp');
      const skip = Math.max(0, target - output.ptsSamples);
      if (skip * 2 < output.samples.length) {
        const samples = output.samples.subarray(skip * 2);
        chunks.push(samples);
        frames += samples.length / 2;
      }
    }
  }

  while (frames < RATE / 2 && !signal.aborted) {
    if (packet >= packets.length) {
      if (fragment >= index.references.length) break;
      if (!batch || fragment > batch.last) {
        batch = await pending;
        if (batch.error) throw batch.error;
        pending = fetchBatch(batch.last + 1, signal);
      }
      const ref = index.references[fragment++];
      const bytes = batch.bytes.subarray(ref.byteRangeStart - batch.start, ref.byteRangeEnd + 1 - batch.start);
      packets = parseCmafFragment(bytes, init.trackId, init);
      packet = 0;
    }
    const sample = packets[packet++];
    if (sample.ptsSamples + sample.durationSamples <= target - .16 * RATE) continue;
    collect(decoder.pushPacket(sample.bytes, {
      ptsSamples: sample.ptsSamples, discontinuity: firstPacket, preroll: false,
    }));
    firstPacket = false;
  }
  const eof = fragment === index.references.length && packet >= packets.length;
  if (eof) {
    let status;
    do {
      status = decoder.flush();
      collect(status);
    } while (status !== 3);
  }
  return { chunks, eof };
}

self.onmessage = ({ data }) => {
  if (data.type !== 'next') {
    generation = data.generation;
    controller?.abort();
    controller = new AbortController();
  }
  const signal = controller.signal;
  task = task.then(async () => {
    if (signal.aborted) return;
    if (data.type === 'open') await open(data.url, signal);
    if (data.type !== 'next') seek(data.position, signal);
    const { chunks, eof } = await decodeNext(signal);
    if (signal.aborted) return;
    self.postMessage({
      generation: data.generation, chunks, eof, objects: verified, duration: duration / RATE,
      position: (target - index.earliestPresentationTime) / RATE,
    }, chunks.map(chunk => chunk.buffer));
  }).catch(() => {
    if (!signal.aborted) self.postMessage({ generation, error: true });
  });
};
