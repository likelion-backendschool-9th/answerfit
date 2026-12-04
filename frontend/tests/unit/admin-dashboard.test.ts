import { describe, expect, it } from "vitest";
import { budgetFigure } from "@/features/admin/dashboard";
import { completionRate, evasiveRate, questionStatsHref, readStatsKind, usageTotals } from "@/features/admin/usage";
import type { ProviderTokens } from "@/features/aitoken/types";

const provider = (change: Partial<ProviderTokens>): ProviderTokens => ({
  provider: "anthropic", label: "Claude", models: [], quotaExhausted: false, keyConfigured: true, active: true,
  connected: true, budgetUsd: 100, spentUsd: 0, remainingUsd: 100, usageUnavailable: false, ...change,
});

describe("관리자 대시보드 AI 예산", () => {
  it("쓰는 모델의 예산 사용률을 반올림하고 80%부터 주의, 100%부터 위험이다", () => {
    expect(budgetFigure([provider({ spentUsd: 79.4 })])).toEqual({ value: "79%", note: "Claude $79.40 / $100.00", tone: undefined });
    expect(budgetFigure([provider({ spentUsd: 80 })]).tone).toBe("warning");
    expect(budgetFigure([provider({ spentUsd: 100 })]).tone).toBe("danger");
    expect(budgetFigure([provider({ spentUsd: 130 })]).value).toBe("130%");
  });

  it("쓰지 않는 모델은 보지 않는다", () => {
    const figure = budgetFigure([provider({ active: false, spentUsd: 500 }), provider({ provider: "openai", label: "GPT", spentUsd: 10 })]);
    expect(figure.note).toBe("GPT $10.00 / $100.00");
  });

  it("예산이 없으면 쓴 돈만, 비용을 못 읽으면 비우고, 쓰는 모델이 없으면 위험이다", () => {
    expect(budgetFigure([provider({ budgetUsd: null, spentUsd: 12.5 })])).toEqual({ value: "$12.50", note: "Claude · 예산 없음" });
    expect(budgetFigure([provider({ spentUsd: null })])).toEqual({ value: "—", note: "Claude 비용을 읽지 못했어요" });
    expect(budgetFigure([provider({ active: false })]).tone).toBe("danger");
  });
});

describe("이용 통계 합계", () => {
  const day = (activeMembers: number, interviewsStarted: number, interviewsCompleted: number) => ({ date: "2026-12-01", signups: 1, withdrawals: 0, activeMembers, interviewsStarted, interviewsCompleted });
  it("활성 회원은 평균과 최댓값, 완료율은 기간 전체로 본다", () => {
    expect(usageTotals([day(10, 4, 3), day(21, 0, 0)])).toEqual({ signups: 2, withdrawals: 0, activeAverage: 16, activePeak: 21, started: 4, completed: 3, rate: 0.75 });
    expect(usageTotals([]).rate).toBeNull();
    expect(completionRate(0, 0)).toBeNull();
  });
});

describe("질문 통계 조건", () => {
  it("모르는 유형은 CS로 읽고 기본값은 주소에서 뺀다", () => {
    expect(readStatsKind({ kind: "pt" })).toBe("cs");
    expect(questionStatsHref("cs", "week")).toBe("/admin/question-stats");
    expect(questionStatsHref("experience", "quarter")).toBe("/admin/question-stats?kind=experience&range=quarter");
    expect(evasiveRate(0, 0)).toBeNull();
    expect(evasiveRate(4, 1)).toBe(0.25);
  });
});
