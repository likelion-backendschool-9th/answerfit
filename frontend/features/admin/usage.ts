import type { TokenRange } from "@/features/aitoken/types";
import type { UsageDay } from "./types";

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
