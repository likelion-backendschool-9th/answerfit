import type { TokenRange } from "@/features/aitoken/types";
import type { QuestionStat, StatsKind, UsageDay, UsageSummary } from "./types";

/** 주소의 range(AI 모델·비용 화면과 같은 값)를 백엔드의 날수로 */
export const RANGE_DAYS: Record<TokenRange, number> = { week: 7, month: 30, quarter: 90 };

export const usageHref = (range: TokenRange) => (range === "week" ? "/admin/usage" : `/admin/usage?range=${range}`);

/** 0~1. 시작한 면접이 없으면 null이다 */
export const completionRate = (started: number, completed: number) => (started === 0 ? null : completed / started);

/** 기간 합계. 활성 회원은 날마다 겹치므로 더하지 않고 하루 평균과 가장 많은 날을 본다 */
export function usageTotals(days: UsageDay[]) {
  const sum = (pick: (day: UsageDay) => number) => days.reduce((total, day) => total + pick(day), 0);
  const started = sum((day) => day.interviewsStarted);
  const completed = sum((day) => day.interviewsCompleted);
  return {
    signups: sum((day) => day.signups),
    withdrawals: sum((day) => day.withdrawals),
    activeAverage: days.length === 0 ? 0 : Math.round(sum((day) => day.activeMembers) / days.length),
    activePeak: Math.max(0, ...days.map((day) => day.activeMembers)),
    started,
    completed,
    rate: completionRate(started, completed),
  };
}

// ---------- 질문 통계 ----------
export const STATS_KINDS: Record<StatsKind, string> = { cs: "CS", personality: "인성", experience: "경험" };

type Params = Record<string, string | string[] | undefined>;
export const readStatsKind = (params: Params): StatsKind => (params.kind === "personality" || params.kind === "experience" ? params.kind : "cs");

export function questionStatsHref(kind: StatsKind, range: TokenRange) {
  const params = new URLSearchParams();
  if (kind !== "cs") params.set("kind", kind);
  if (range !== "week") params.set("range", range);
  const text = params.toString();
  return text ? `/admin/question-stats?${text}` : "/admin/question-stats";
}

/** 답한 것 중 회피·경험 없음으로 본 비율. 답한 것이 없으면 null이다 */
export const evasiveRate = (answered: number, evasive: number) => (answered === 0 ? null : evasive / answered);

/** 질문 통계 위 요약 줄의 합계. 평균 점수는 평가를 마친 답변 수로 가중한다 */
export function questionSummary(rows: QuestionStat[]) {
  const sum = (pick: (row: QuestionStat) => number) => rows.reduce((total, row) => total + pick(row), 0);
  const scored = sum((row) => row.scored);
  return {
    asked: sum((row) => row.asked),
    averageScore: scored === 0 ? null : sum((row) => (row.averageScore ?? 0) * row.scored) / scored,
    evasiveRate: evasiveRate(sum((row) => row.answered), sum((row) => row.evasive)),
  };
}


/** 오늘부터 거꾸로 size일씩 묶는다. 맨 앞 묶음만 size보다 짧을 수 있다 */
export function groupDays<T>(days: T[], size: number): T[][] {
  const groups: T[][] = [];
  for (let end = days.length; end > 0; end -= size) groups.unshift(days.slice(Math.max(0, end - size), end));
  return groups;
}

/** 첫날부터 그날까지의 합 */
export function cumulative(values: number[]): number[] {
  let total = 0;
  return values.map((value) => (total += value));
}

const ratio = (part: number, whole: number) => (whole === 0 ? null : part / whole);

/**
 * 재방문율: 활성 회원 중 이틀 이상 들어온 비율. 전환율: 활성 회원 중 면접을 시작한 비율.
 * 분석 실패율: 분석이 끝난 회차(완료 + 실패) 중 실패. 진행 중·분석 중은 아직 결과가 없어 뺀다
 */
export function summaryRates(summary: UsageSummary) {
  const completed = summary.statuses.COMPLETED ?? 0;
  const failed = summary.statuses.ANALYSIS_FAILED ?? 0;
  return {
    returning: ratio(summary.returningMembers, summary.activeMembers),
    conversion: ratio(summary.interviewers, summary.activeMembers),
    failure: ratio(failed, completed + failed),
  };
}
