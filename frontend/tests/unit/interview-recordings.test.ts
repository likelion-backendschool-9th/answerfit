import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { beginRecording, saveAnswerAudio, saveRecording, recordingUrl, uploadAnswerRecording, uploadRecording, uploadRecordings, discardRecordings } from "@/features/interview/recordings";
const fetcher = vi.fn<typeof fetch>();
beforeEach(() => { vi.stubGlobal("fetch", fetcher); fetcher.mockReset(); fetcher.mockResolvedValue(new Response(null, { status: 204 })); });
afterEach(() => vi.unstubAllGlobals());
it("새로고침 뒤 서버 영상이 있는 문항만 인증 프록시 주소를 쓴다", () => {
  expect(recordingUrl("fresh", "q")).toBeNull();
  expect(recordingUrl("fresh", "q", true)).toBe("/api/interviews/fresh/questions/q/video");
});
it("녹화 종료를 기다린 뒤 저장하며 중복 업로드를 막는다", async () => {
  beginRecording("wait", "q");
  const finished = uploadRecordings("wait");
  expect(fetcher).not.toHaveBeenCalled();
  saveRecording("wait", "q", new Blob(["video"], { type: "video/webm" }));
  await finished; await uploadRecordings("wait");
  expect(fetcher).toHaveBeenCalledTimes(1);
  expect(fetcher.mock.calls[0][1]?.method).toBe("PUT");
});
it("답변을 보내기 전에 그 문항의 녹화가 끝나 올라갈 때까지 기다린다", async () => {
  beginRecording("answer", "q");
  let done = false;
  const waiting = uploadAnswerRecording("answer", "q").then(() => { done = true; });
  await Promise.resolve();
  expect(done).toBe(false);
  saveRecording("answer", "q", new Blob(["video"], { type: "video/webm" }));
  await waiting;
  expect(fetcher).toHaveBeenCalledTimes(1);
  await uploadAnswerRecording("answer", "other");
  expect(fetcher).toHaveBeenCalledTimes(1);
});
it("답변 녹화는 한 번 더 올려 보고, 그래도 실패하면 알린다", async () => {
  saveRecording("flaky", "q", new Blob(["video"], { type: "video/webm" }));
  fetcher.mockResolvedValueOnce(new Response(null, { status: 503 }));
  await uploadAnswerRecording("flaky", "q");
  expect(fetcher).toHaveBeenCalledTimes(2);

  saveRecording("down", "q", new Blob(["video"], { type: "video/webm" }));
  fetcher.mockResolvedValueOnce(new Response(null, { status: 503 })).mockResolvedValueOnce(new Response(null, { status: 503 }));
  await expect(uploadAnswerRecording("down", "q")).rejects.toThrow("영상을 저장하지 못했어요");
  expect(fetcher).toHaveBeenCalledTimes(4);
});
it("답변 음성을 영상보다 먼저 올리고, 올린 음성은 다시 올리지 않는다", async () => {
  saveAnswerAudio("voice", "q", new Blob(["RIFF"], { type: "audio/wav" }));
  saveRecording("voice", "q", new Blob(["video"], { type: "video/webm" }));
  await uploadAnswerRecording("voice", "q");
  expect(fetcher.mock.calls.map(([url]) => url)).toEqual(["/api/interviews/voice/questions/q/audio", "/api/interviews/voice/questions/q/video"]);
  expect((fetcher.mock.calls[0][1]?.body as FormData).get("audio")).toBeInstanceOf(Blob);
  await uploadAnswerRecording("voice", "q");
  expect(fetcher).toHaveBeenCalledTimes(2);
});
it("실패한 업로드는 로컬 원본을 남기고 재시도한다", async () => {
  saveRecording("retry", "q", new Blob(["video"], { type: "video/webm" }));
  fetcher.mockResolvedValueOnce(Response.json({ error: { detail: "용량 초과" } }, { status: 400 }));
  await expect(uploadRecording("retry", "q")).rejects.toThrow("용량 초과");
  expect(recordingUrl("retry", "q")).toMatch(/^blob:/);
  await uploadRecordings("retry"); expect(fetcher).toHaveBeenCalledTimes(2);
});
it("서버 정리에 실패하면 로컬 원본도 지우지 않는다", async () => {
  saveRecording("discard", "q", new Blob(["video"]));
  fetcher.mockResolvedValueOnce(new Response(null, { status: 503 }));
  await expect(discardRecordings("discard")).rejects.toThrow();
  expect(recordingUrl("discard", "q")).not.toBeNull();
  await discardRecordings("discard"); expect(recordingUrl("discard", "q")).toBeNull();
});
