import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { watchAnalysis } from "@/features/document/analysis-refresh";
const start = "2026-12-02T00:00:00Z";
beforeEach(() => { vi.useFakeTimers(); vi.setSystemTime(new Date(start)); });
afterEach(() => { vi.clearAllTimers(); vi.useRealTimers(); });
it("시작 시각 3분 경계에서 폴링을 멈추고 재시도 대상을 알린다", () => {
  const refresh = vi.fn(), expired = vi.fn();
  watchAnalysis([{ id: "1", startedAt: start }], refresh, expired);
  vi.advanceTimersByTime(179999);
  expect(expired).toHaveBeenLastCalledWith([]);
  vi.advanceTimersByTime(1);
  expect(expired).toHaveBeenLastCalledWith([`1:${start}`]);
  const calls = refresh.mock.calls.length;
  vi.advanceTimersByTime(180000);
  expect(refresh).toHaveBeenCalledTimes(calls);
});
it("새로고침해도 원래 시작 시각에서 만료한다", () => {
  vi.setSystemTime(Date.parse(start) + 179000);
  const refresh = vi.fn(), expired = vi.fn();
  watchAnalysis([{ id: "1", startedAt: start }], refresh, expired);
  vi.advanceTimersByTime(3000);
  expect(expired).toHaveBeenLastCalledWith([`1:${start}`]);
  expect(vi.getTimerCount()).toBe(0);
});
it("재시도한 새 작업은 새 시작 시각으로 다시 조회한다", () => {
  const refresh = vi.fn(), expired = vi.fn();
  vi.setSystemTime(Date.parse(start) + 180000);
  const stop = watchAnalysis([{ id: "1", startedAt: start }], refresh, expired);
  vi.advanceTimersByTime(0); stop();
  const retry = new Date().toISOString();
  watchAnalysis([{ id: "1", startedAt: retry }], refresh, expired);
  vi.advanceTimersByTime(3000);
  expect(expired).toHaveBeenLastCalledWith([]);
  expect(refresh).toHaveBeenCalledOnce();
});
it("끝난 그룹만 재시도 가능하게 하고 진행 중인 그룹은 계속 조회한다", () => {
  const refresh = vi.fn(), expired = vi.fn();
  const earlier = new Date(Date.parse(start) - 180000).toISOString();
  watchAnalysis([{ id: "old", startedAt: earlier }, { id: "new", startedAt: start }], refresh, expired);
  vi.advanceTimersByTime(3000);
  expect(expired).toHaveBeenLastCalledWith([`old:${earlier}`]);
  expect(refresh).toHaveBeenCalledOnce();
});
it("시작 시각이 없거나 잘못됐으면 무한 조회하지 않는다", () => {
  const refresh = vi.fn(), expired = vi.fn();
  watchAnalysis([{ id: "missing", startedAt: null }, { id: "invalid", startedAt: "invalid" }], refresh, expired);
  vi.advanceTimersByTime(9000);
  expect(refresh).not.toHaveBeenCalled();
  expect(expired).toHaveBeenLastCalledWith(["missing:", "invalid:invalid"]);
});
it("목록을 떠나면 예약된 조회를 해제한다", () => {
  const refresh = vi.fn();
  const stop = watchAnalysis([{ id: "1", startedAt: start }], refresh, vi.fn());
  stop(); vi.advanceTimersByTime(180000);
  expect(refresh).not.toHaveBeenCalled();
});
