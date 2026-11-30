/** 달력 계산. 날짜는 YYYY-MM-DD, 달은 YYYY-MM 문자열로 다룬다(시간대를 타지 않게 UTC로 센다) */

const DAY_MS = 24 * 60 * 60 * 1000;

export const addDays = (date: string, days: number) => new Date(Date.parse(`${date}T00:00:00Z`) + days * DAY_MS).toISOString().slice(0, 10);

/** "2026-12" → 달력 칸. 1일 앞의 요일 수만큼 빈칸(null)을 두고 날짜(YYYY-MM-DD)를 잇는다. 첫 칸은 일요일 */
export function monthDays(month: string): (string | null)[] {
  const [year, index] = month.split("-").map(Number);
  const blanks = new Date(Date.UTC(year, index - 1, 1)).getUTCDay();
  const count = new Date(Date.UTC(year, index, 0)).getUTCDate();
  return [...Array<null>(blanks).fill(null), ...Array.from({ length: count }, (_, i) => `${month}-${String(i + 1).padStart(2, "0")}`)];
}

/** "2026-12"에서 by달 옮긴 달 */
export function shiftMonth(month: string, by: number) {
  const [year, index] = month.split("-").map(Number);
  return new Date(Date.UTC(year, index - 1 + by, 1)).toISOString().slice(0, 7);
}
