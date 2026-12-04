import { describe, expect, it } from "vitest";
import { axisTicks, budgetFigure, donutSlices, movingAverage, weekday } from "@/features/admin/dashboard";
import { completionRate, cumulative, evasiveRate, groupDays, questionStatsHref, questionSummary, readStatsKind, summaryRates, usageTotals } from "@/features/admin/usage";
import type { QuestionStat } from "@/features/admin/types";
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

describe("관리자 대시보드 그래프", () => {
  it("세로축 눈금은 0부터 1·2·5 간격이고 건수라 1보다 작지 않다", () => {
    expect(axisTicks(0)).toEqual([0, 1, 2, 3, 4]);
    expect(axisTicks(3)).toEqual([0, 1, 2, 3, 4]);
    expect(axisTicks(37)).toEqual([0, 10, 20, 30, 40]);
    expect(axisTicks(41)).toEqual([0, 20, 40, 60, 80]);
    expect(axisTicks(1200)).toEqual([0, 500, 1000, 1500, 2000]);
  });

  it("도넛 조각은 앞 조각이 끝난 자리에서 시작하고 합이 0이면 모두 비운다", () => {
    expect(donutSlices([30, 10])).toEqual([{ start: 0, size: 0.75 }, { start: 0.75, size: 0.25 }]);
    expect(donutSlices([0, 0])).toEqual([{ start: 0, size: 0 }, { start: 0, size: 0 }]);
  });

  it("7일 평균은 그날까지 7일을 보고 앞쪽은 있는 날만 본다", () => {
    expect(movingAverage([7, 7, 7, 7, 7, 7, 14], 7).at(-1)).toBe(8);
    expect(movingAverage([2, 4], 7)).toEqual([2, 3]);
    expect(movingAverage([1, 2, 3, 4], 2)).toEqual([1, 1.5, 2.5, 3.5]);
  });

  it("한국 날짜의 요일을 시간대와 상관없이 고른다", () => {
    expect(weekday("2026-12-05")).toBe("토");
    expect(weekday("2026-11-30")).toBe("월");
  });
});

describe("질문 통계 합계", () => {
  const row = (key: string, answered: number, evasive: number, scored: number, averageScore: number | null): QuestionStat =>
    ({ key, code: null, content: key, asked: answered, answered, evasive, scored, averageScore });

  it("평균 점수는 평가한 답변 수로 가중하고 평가가 없으면 비운다", () => {
    expect(questionSummary([row("a", 10, 1, 3, 90), row("b", 10, 3, 1, 50)])).toEqual({ asked: 20, averageScore: 80, evasiveRate: 0.2 });
    expect(questionSummary([row("a", 0, 0, 0, null)])).toEqual({ asked: 0, averageScore: null, evasiveRate: null });
  });
});

describe("이용 통계 묶기", () => {
  it("오늘부터 거꾸로 묶어 짧은 묶음은 맨 앞에 둔다", () => {
    expect(groupDays([1, 2, 3, 4, 5, 6, 7, 8, 9], 7)).toEqual([[1, 2], [3, 4, 5, 6, 7, 8, 9]]);
    expect(groupDays([1, 2], 7)).toEqual([[1, 2]]);
    expect(groupDays([], 7)).toEqual([]);
  });

  it("누적은 첫날부터 그날까지 더한다", () => {
    expect(cumulative([2, 0, 3])).toEqual([2, 2, 5]);
  });
});

describe("이용 통계 기간 요약 비율", () => {
  const base = { companyTypes: {}, interviewTypes: {}, startsByWeekdayHour: [] };

  it("재방문·전환은 활성 회원으로, 분석 실패는 분석이 끝난 회차로 나눈다", () => {
    const rates = summaryRates({ ...base, activeMembers: 40, returningMembers: 10, interviewers: 20, statuses: { COMPLETED: 18, ANALYSIS_FAILED: 2, IN_PROGRESS: 5 } });
    expect(rates).toEqual({ returning: 0.25, conversion: 0.5, failure: 0.1 });
  });

  it("나눌 수가 없으면 비운다", () => {
    expect(summaryRates({ ...base, activeMembers: 0, returningMembers: 0, interviewers: 0, statuses: { IN_PROGRESS: 2 } })).toEqual({ returning: null, conversion: null, failure: null });
  });
});
