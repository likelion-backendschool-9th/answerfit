import "server-only";
import type { UsageDay } from "@/features/admin/types";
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
