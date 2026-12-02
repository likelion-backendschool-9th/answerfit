/** 답변 음성을 STT로 보내는 형식. Azure 빠른 전사가 모든 브라우저에서 받는 형식이 WAV라 직접 만든다(#137) */
export const WAV_RATE = 16000;

/** 브라우저 마이크의 표본(보통 48kHz)을 16kHz로 줄인다. 구간 평균이라 가볍고, 말소리 인식에는 충분하다 */
export function downsample(input: Float32Array, from: number, to = WAV_RATE): Float32Array {
  if (from <= to) return input;
  const ratio = from / to;
  const output = new Float32Array(Math.floor(input.length / ratio));
  for (let index = 0; index < output.length; index++) {
    const start = Math.floor(index * ratio);
    const end = Math.min(input.length, Math.floor((index + 1) * ratio));
    let sum = 0;
    for (let at = start; at < end; at++) sum += input[at];
    output[index] = end > start ? sum / (end - start) : 0;
  }
  return output;
}

/** 모노 16비트 PCM WAV */
export function encodeWav(samples: Float32Array, rate = WAV_RATE): Blob {
  const buffer = new ArrayBuffer(44 + samples.length * 2);
  const view = new DataView(buffer);
  const text = (offset: number, value: string) => [...value].forEach((char, index) => view.setUint8(offset + index, char.charCodeAt(0)));
  text(0, "RIFF");
  view.setUint32(4, 36 + samples.length * 2, true);
  text(8, "WAVE");
  text(12, "fmt ");
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, 1, true);
  view.setUint32(24, rate, true);
  view.setUint32(28, rate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  text(36, "data");
  view.setUint32(40, samples.length * 2, true);
  samples.forEach((sample, index) => {
    const clipped = Math.max(-1, Math.min(1, sample));
    view.setInt16(44 + index * 2, clipped < 0 ? clipped * 0x8000 : clipped * 0x7fff, true);
  });
  return new Blob([buffer], { type: "audio/wav" });
}

export type WavCapture = { pause: () => void; resume: () => void; stop: () => Promise<Blob> };

/**
 * 스트림의 마이크 소리만 WAV로 녹음한다. 소리 장치를 열지 못하면 null이다.
 * shortcut: ScriptProcessorNode는 표준에서 권하지 않지만 Safari까지 모듈 파일 없이 돈다. 막히면 AudioWorklet으로 옮긴다.
 */
export function captureWav(stream: MediaStream): WavCapture | null {
  if (typeof AudioContext === "undefined" || stream.getAudioTracks().length === 0) return null;
  const context = new AudioContext();
  const source = context.createMediaStreamSource(stream);
  const processor = context.createScriptProcessor(4096, 1, 1);
  const chunks: Float32Array[] = [];
  let paused = false;
  processor.onaudioprocess = (event) => {
    if (!paused) chunks.push(new Float32Array(event.inputBuffer.getChannelData(0)));
  };
  source.connect(processor);
  // 출력에 이어야 브라우저가 처리 함수를 부른다. 내보내는 소리는 없다.
  processor.connect(context.destination);
  return {
    pause: () => (paused = true),
    resume: () => (paused = false),
    async stop() {
      processor.disconnect();
      source.disconnect();
      await context.close().catch(() => {});
      const total = chunks.reduce((sum, chunk) => sum + chunk.length, 0);
      const joined = new Float32Array(total);
      let offset = 0;
      for (const chunk of chunks) {
        joined.set(chunk, offset);
        offset += chunk.length;
      }
      return encodeWav(downsample(joined, context.sampleRate));
    },
  };
}
