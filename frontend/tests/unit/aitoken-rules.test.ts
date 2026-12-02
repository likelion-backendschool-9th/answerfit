import { describe, expect, it } from "vitest";
import { compare, formatDay, periods, formatRate, perRequest, rangeHref, readBudget, readRange, taskLabel, tokensPerRequest } from "@/features/aitoken/rules";

describe("AI 토큰 관리 규칙", () => {
  it("기간은 week·month·quarter만 받고 나머지는 최근 7일이다", () => {
    expect(readRange({ range: "quarter" })).toBe("quarter");
    expect(readRange({ range: "day" })).toBe("week");
    expect(readRange({})).toBe("week");
    expect(rangeHref("week")).toBe("/admin/ai-tokens");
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

  it("요청당 값은 요청이 없으면 비우고, 비교는 두 값이 다 있을 때만 큰 쪽이 몇 % 더 쓰는지 낸다", () => {
    expect(perRequest(100, 0)).toBeNull();
    expect(tokensPerRequest({ requests: 4, inputTokens: 300, outputTokens: 100 })).toBe(100);
    expect(compare(114, 100)).toEqual({ more: "a", diff: 14 });
    expect(compare(100, 124)).toEqual({ more: "b", diff: 24 });
    expect(compare(null, 100)).toBeNull();
    expect(formatRate(17, 4210)).toBe("0.4%");
    expect(formatRate(0, 0)).toBe("0%");
  });

  it("작업은 한국어 이름, 모르는 작업은 ID 그대로, 날짜는 월. 일.이다", () => {
    expect(taskLabel("turn_check")).toBe("경험·인성 턴 판정");
    expect(taskLabel("new_task")).toBe("new_task");
    expect(formatDay("2026-12-03")).toBe("12/3");
    expect(
      periods([
        { day: "2026-12-01", requests: {} },
        { day: "2026-12-02", requests: { anthropic: 5 } },
        { day: "2026-12-03", requests: {} },
        { day: "2026-12-04", requests: { anthropic: 1, openai: 9 } },
        { day: "2026-12-05", requests: { openai: 2 } },
      ]),
    ).toEqual([
      { provider: "anthropic", from: "2026-12-01", to: "2026-12-03", days: 3, requests: 5 },
      { provider: "openai", from: "2026-12-04", to: "2026-12-05", days: 2, requests: 12 },
    ]);
    expect(periods([{ day: "2026-12-01", requests: {} }])).toEqual([]);
  });
});
