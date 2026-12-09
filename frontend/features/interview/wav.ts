/** STT에 보내는 답변 음성. 16kHz 모노 16비트 WAV는 1분에 약 1.9MB다 */
const RATE = 16000;
/** 백엔드 AUDIO_MAX와 같다. 넘으면 보내지 않고 서버가 영상으로 글자를 만든다 */
const MAX_BYTES = 25 * 1024 * 1024;

/** 마이크 샘플을 16kHz 모노 WAV로 만든다. 입력이 16kHz보다 낮으면 그 빠르기를 그대로 쓴다 */
export function encodeWav(chunks: Float32Array[], inputRate: number): Blob {
  const total = chunks.reduce((sum, chunk) => sum + chunk.length, 0);
  const input = new Float32Array(total);
  let offset = 0;
  for (const chunk of chunks) { input.set(chunk, offset); offset += chunk.length; }
  const rate = Math.min(RATE, inputRate);
  const ratio = inputRate / rate;
  const length = Math.floor(total / ratio);
  const view = new DataView(new ArrayBuffer(44 + length * 2));
  const text = (at: number, value: string) => [...value].forEach((char, index) => view.setUint8(at + index, char.charCodeAt(0)));
  text(0, "RIFF"); view.setUint32(4, 36 + length * 2, true); text(8, "WAVE");
  text(12, "fmt "); view.setUint32(16, 16, true); view.setUint16(20, 1, true); view.setUint16(22, 1, true);
  view.setUint32(24, rate, true); view.setUint32(28, rate * 2, true); view.setUint16(32, 2, true); view.setUint16(34, 16, true);
  text(36, "data"); view.setUint32(40, length * 2, true);
  for (let index = 0; index < length; index++) {
    // 줄일 때 구간 평균을 내 높은 소리가 접혀 들어오는 것을 줄인다
    const start = Math.floor(index * ratio);
    const end = Math.max(start + 1, Math.floor((index + 1) * ratio));
    let sum = 0;
    for (let at = start; at < end; at++) sum += input[at];
    const sample = Math.max(-1, Math.min(1, sum / (end - start)));
    view.setInt16(44 + index * 2, sample < 0 ? sample * 0x8000 : sample * 0x7fff, true);
  }
  return new Blob([view.buffer], { type: "audio/wav" });
}

export type AudioCapture = { pause: () => void; resume: () => void; stop: () => Blob | null };

/** 영상 녹화와 함께 답변 음성만 따로 담는다. 브라우저가 지원하지 않으면 null */
export function captureAudio(stream: MediaStream): AudioCapture | null {
  if (typeof AudioContext === "undefined" || stream.getAudioTracks().length === 0) return null;
  const context = new AudioContext();
  void context.resume();
  const source = context.createMediaStreamSource(stream);
  // shortcut: ScriptProcessorNode는 폐기 예정 API다. 브라우저가 없애면 AudioWorklet으로 옮긴다.
  const processor = context.createScriptProcessor(4096, 1, 1);
  const chunks: Float32Array[] = [];
  let paused = false;
  processor.onaudioprocess = ({ inputBuffer }) => { if (!paused) chunks.push(new Float32Array(inputBuffer.getChannelData(0))); };
  source.connect(processor);
  // 출력은 무음이다. destination에 이어야 Chrome이 onaudioprocess를 부른다
  processor.connect(context.destination);
  return {
    pause: () => { paused = true; },
    resume: () => { paused = false; },
    stop: () => {
      processor.onaudioprocess = null;
      source.disconnect(); processor.disconnect(); void context.close();
      if (chunks.length === 0) return null;
      const wav = encodeWav(chunks, context.sampleRate);
      return wav.size <= MAX_BYTES ? wav : null;
    },
  };
}
