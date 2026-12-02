import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { questionSpeechUrl, SERVER_SPEECH_WAIT_MS, speak } from "@/features/interview/speech";

class FakeAudio {
  static last: FakeAudio;
  static rejectPlay = false;
  onended: (() => void) | null = null;
  onerror: (() => void) | null = null;
  onplaying: (() => void) | null = null;
  paused = false;
  constructor(readonly src: string) { FakeAudio.last = this; }
  play() { return FakeAudio.rejectPlay ? Promise.reject(new Error("NotAllowedError")) : Promise.resolve(); }
  pause() { this.paused = true; }
}

beforeEach(() => { vi.useFakeTimers(); vi.stubGlobal("Audio", FakeAudio); FakeAudio.rejectPlay = false; });
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

it("서버 음성을 다 재생하면 한 번만 다음 단계로 넘어간다", async () => {
  const onEnd = vi.fn();
  speak("질문", onEnd, questionSpeechUrl("7", "3"));
  expect(FakeAudio.last.src).toBe("/api/interviews/7/questions/3/speech");
  FakeAudio.last.onended?.(); FakeAudio.last.onended?.();
  await vi.runAllTimersAsync();
  expect(onEnd).toHaveBeenCalledTimes(1);
});

it("서버 음성을 재생하지 못하면 브라우저 음성으로 대신 읽는다", async () => {
  FakeAudio.rejectPlay = true;
  const onEnd = vi.fn();
  speak("질문", onEnd, "/api/interviews/speech-sample");
  await vi.advanceTimersByTimeAsync(0);
  expect(FakeAudio.last.paused).toBe(true);
  expect(onEnd).not.toHaveBeenCalled();
  // 브라우저 음성이 없으면 읽는 시간(최소 3초)만큼 기다린다
  await vi.advanceTimersByTimeAsync(3000);
  expect(onEnd).toHaveBeenCalledTimes(1);
});

it("서버 음성이 정해진 시간 안에 시작하지 않으면 브라우저 음성으로 넘어간다", async () => {
  const onEnd = vi.fn();
  speak("질문", onEnd, "/api/interviews/speech-sample");
  await vi.advanceTimersByTimeAsync(SERVER_SPEECH_WAIT_MS);
  expect(FakeAudio.last.paused).toBe(true);
  await vi.advanceTimersByTimeAsync(3000);
  expect(onEnd).toHaveBeenCalledTimes(1);
});

it("서버 음성이 재생을 시작하면 오래 걸려도 기다린다", async () => {
  const onEnd = vi.fn();
  speak("질문", onEnd, "/api/interviews/speech-sample");
  FakeAudio.last.onplaying?.();
  await vi.advanceTimersByTimeAsync(SERVER_SPEECH_WAIT_MS * 3);
  expect(FakeAudio.last.paused).toBe(false);
  expect(onEnd).not.toHaveBeenCalled();
  FakeAudio.last.onended?.();
  expect(onEnd).toHaveBeenCalledTimes(1);
});

it("멈추면 서버 음성과 대신 읽던 음성 모두 끝내고 넘어가지 않는다", async () => {
  const onEnd = vi.fn();
  const stop = speak("질문", onEnd, "/api/interviews/speech-sample");
  FakeAudio.last.onerror?.();
  stop();
  await vi.runAllTimersAsync();
  expect(onEnd).not.toHaveBeenCalled();
});
