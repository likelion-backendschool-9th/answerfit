import { afterEach, expect, it, vi } from "vitest";
import { useAnalysisRefresh } from "@/features/document/useAnalysisRefresh";
const mock = vi.hoisted(() => ({ refresh: vi.fn(), cleanups: [] as (() => void)[] }));
vi.mock("next/navigation", () => ({ useRouter: () => ({ refresh: mock.refresh }) }));
vi.mock("react", () => ({
  useEffect: (effect: () => (() => void) | undefined) => { const cleanup = effect(); if (cleanup) mock.cleanups.push(cleanup); },
  useState: (initial: unknown) => [initial, vi.fn()],
}));
afterEach(() => { mock.cleanups.splice(0).forEach(cleanup => cleanup()); vi.useRealTimers(); mock.refresh.mockClear(); });
it("실제 목록 hook도 작업 시작 3분 뒤 추가 refresh를 예약하지 않는다", () => {
  vi.useFakeTimers(); vi.setSystemTime(new Date("2026-12-02T00:00:00Z"));
  useAnalysisRefresh([{ id: "1", analyzing: true, analysisStartedAt: new Date().toISOString() }]);
  vi.advanceTimersByTime(180000);
  const count = mock.refresh.mock.calls.length;
  vi.advanceTimersByTime(9000);
  expect(mock.refresh).toHaveBeenCalledTimes(count);
});
