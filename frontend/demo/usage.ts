import "server-only";
import type { UsageDay, UsageSummary } from "@/features/admin/types";
import { addDays } from "@/features/interview/result";
import { todayInSeoul } from "@/features/interview/setup";

/** 시연용 이용 통계. 날짜마다 같은 값이 나오도록 날짜 번호로 만든다 */
export async function demoUsage(days: number): Promise<UsageDay[]> {
  const today = todayInSeoul(new Date());
  return Array.from({ length: days }, (_, index) => {
    const date = addDays(today, index - days + 1);
    const n = Number(date.replaceAll("-", ""));
    const weekend = [0, 6].includes(new Date(`${date}T00:00:00+09:00`).getUTCDay());
    const started = (n % 7) + (weekend ? 2 : 6);
    return {
      date,
      signups: n % 5,
      withdrawals: n % 11 === 0 ? 1 : 0,
      activeMembers: (n % 9) + (weekend ? 12 : 24),
      interviewsStarted: started,
      interviewsCompleted: Math.max(0, started - (n % 4)),
    };
  });
}

/** 시간대별 시작 비율. 점심과 저녁에 몰린다 */
const HOUR_WEIGHT = [1, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 4, 6, 5, 4, 4, 5, 5, 6, 8, 10, 11, 9, 4];

/** 시연용 기간 요약. demoUsage와 같은 날짜 값으로 맞춘다 */
export async function demoUsageSummary(days: number): Promise<UsageSummary> {
  const rows = await demoUsage(days);
  const started = rows.reduce((sum, day) => sum + day.interviewsStarted, 0);
  const completed = rows.reduce((sum, day) => sum + day.interviewsCompleted, 0);
  const failed = Math.round(started * 0.03);
  const active = Math.round(Math.max(...rows.map((day) => day.activeMembers)) * (1 + days / 15));
  const weight = HOUR_WEIGHT.reduce((sum, value) => sum + value, 0);
  const grid = Array.from({ length: 7 }, () => Array<number>(24).fill(0));
  for (const day of rows) {
    const weekday = (new Date(`${day.date}T00:00:00+09:00`).getUTCDay() + 6) % 7;
    // 그날 시작 수를 시간대 비율의 누적 위치에 하나씩 놓아 합이 정확히 맞게 한다
    const n = Number(day.date.replaceAll("-", ""));
    for (let k = 0; k < day.interviewsStarted; k++) {
      let at = (((k + 0.5) / day.interviewsStarted + (n % 13) / 97) % 1) * weight;
      const hour = HOUR_WEIGHT.findIndex((value) => (at -= value) < 0);
      grid[weekday][hour] += 1;
    }
  }
  return {
    activeMembers: active,
    returningMembers: Math.round(active * 0.58),
    interviewers: Math.round(active * 0.41),
    companyTypes: { PRIVATE: Math.round(started * 0.72), PUBLIC: started - Math.round(started * 0.72) },
    interviewTypes: { EXPERIENCE: Math.round(started * 0.45), CS: Math.round(started * 0.38), PERSONALITY: Math.round(started * 0.24), PT: Math.round(started * 0.08) },
    statuses: { COMPLETED: completed, ANALYSIS_FAILED: failed, ANALYZING: 1, IN_PROGRESS: Math.max(0, started - completed - failed - 1) },
    startsByWeekdayHour: grid,
  };
}
