import { expect, it } from "vitest";
import { encodeWav } from "@/features/interview/wav";

it("마이크 샘플을 16kHz 모노 16비트 WAV로 줄여 만든다", async () => {
  // 48kHz 0.1초 = 4800개 → 16kHz 1600개
  const wav = encodeWav([new Float32Array(2400).fill(0.5), new Float32Array(2400).fill(-1)], 48000);
  const view = new DataView(await wav.arrayBuffer());
  const text = (at: number) => String.fromCharCode(...new Uint8Array(view.buffer, at, 4));
  expect(wav.type).toBe("audio/wav");
  expect([text(0), text(8), text(12), text(36)]).toEqual(["RIFF", "WAVE", "fmt ", "data"]);
  expect([view.getUint16(22, true), view.getUint32(24, true), view.getUint16(34, true)]).toEqual([1, 16000, 16]);
  expect(view.getUint32(40, true)).toBe(1600 * 2);
  expect(view.getInt16(44, true)).toBe(Math.floor(0.5 * 0x7fff));
  expect(view.getInt16(44 + 1599 * 2, true)).toBe(-0x8000);
});
