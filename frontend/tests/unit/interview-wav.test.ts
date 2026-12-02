import { expect, it } from "vitest";
import { downsample, encodeWav, WAV_RATE } from "@/features/interview/wav";

it("48kHz를 16kHz로 줄이며 구간을 평균한다", () => {
  const input = Float32Array.from([0, 0.3, 0.6, 1, 1, 1]);
  expect([...downsample(input, 48000)].map((value) => Number(value.toFixed(2)))).toEqual([0.3, 1]);
  expect(downsample(input, 16000)).toBe(input);
});

it("모노 16비트 PCM WAV 머리말과 표본을 쓴다", async () => {
  const blob = encodeWav(Float32Array.from([0, 1, -1, 2]));
  const view = new DataView(await blob.arrayBuffer());
  const text = (offset: number) => String.fromCharCode(...new Uint8Array(view.buffer, offset, 4));
  expect(blob.type).toBe("audio/wav");
  expect([text(0), text(8), text(12), text(36)]).toEqual(["RIFF", "WAVE", "fmt ", "data"]);
  expect([view.getUint16(22, true), view.getUint32(24, true), view.getUint16(34, true)]).toEqual([1, WAV_RATE, 16]);
  expect(view.getUint32(40, true)).toBe(8);
  // 1을 넘는 값은 잘라 넣는다
  expect([view.getInt16(44, true), view.getInt16(46, true), view.getInt16(48, true), view.getInt16(50, true)]).toEqual([0, 32767, -32768, 32767]);
});
