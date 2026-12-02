import { describe, expect, it } from "vitest";
import { axis, pointLabel, rangeHref, readBudget, readRange } from "@/features/aitoken/rules";

describe("AI 토큰 관리 규칙", () => {
  it("기간은 day·week·month만 받고 나머지는 하루다", () => {
    expect(readRange({ range: "week" })).toBe("week");
    expect(readRange({ range: "year" })).toBe("day");
    expect(readRange({})).toBe("day");
    expect(rangeHref("day")).toBe("/admin/ai-tokens");
    expect(rangeHref("month")).toBe("/admin/ai-tokens?range=month");
  });

  it("월 예산은 비우면 지우고, 0.01~1,000,000달러에 소수 둘째 자리까지다", () => {
    expect(readBudget(" ")).toEqual({ value: null });
    expect(readBudget("1,000")).toEqual({ value: 1000 });
    expect(readBudget("0.5")).toEqual({ value: 0.5 });
    expect(readBudget("0")).toHaveProperty("error");
    expect(readBudget("1.234")).toHaveProperty("error");
    expect(readBudget("1000000.01")).toHaveProperty("error");
    expect(readBudget("-3")).toHaveProperty("error");
  });

  it("y축은 0부터 깔끔한 간격 4칸으로 최댓값을 덮는다", () => {
    expect(axis(0)).toEqual([0, 1, 2, 3, 4]);
    expect(axis(9_000)).toEqual([0, 2500, 5000, 7500, 10000]);
    expect(axis(120)).toEqual([0, 50, 100, 150, 200]);
    for (const max of [7, 333, 98_765]) expect(axis(max)[4]).toBeGreaterThanOrEqual(max);
  });

  it("하루는 한국 시각, 일별 구간은 UTC 날짜로 이름 붙인다", () => {
    expect(pointLabel("2026-12-15T05:00:00Z", "day")).toBe("14시");
    expect(pointLabel("2026-12-14T00:00:00Z", "week")).toBe("12. 14.");
  });
});
