import type { TokenRange } from "./types";

export const RANGES: Record<TokenRange, string> = { day: "하루", week: "일주일", month: "한 달" };
/** 백엔드와 같다 (docs/backend/aitoken/token-usage.md) */
export const BUDGET_MAX = 1_000_000;

export function readRange(params: Record<string, string | string[] | undefined>): TokenRange {
  const value = params.range;
  return value === "week" || value === "month" ? value : "day";
}

export const rangeHref = (range: TokenRange) => (range === "day" ? "/admin/ai-tokens" : `/admin/ai-tokens?range=${range}`);

/** 비우면 예산을 지운다(null). 0.01~1,000,000달러, 소수 둘째 자리까지 */
export function readBudget(raw: string): { value: number | null } | { error: string } {
  const text = raw.trim().replaceAll(",", "");
  if (text === "") return { value: null };
  if (!/^\d+(\.\d{1,2})?$/.test(text)) return { error: "달러 금액을 숫자로 써 주세요. 소수는 둘째 자리까지예요." };
  const value = Number(text);
  if (value <= 0 || value > BUDGET_MAX) return { error: "월 예산은 0.01~1,000,000달러로 정해 주세요." };
  return { value };
}

const usd = new Intl.NumberFormat("en-US", { style: "currency", currency: "USD" });
export const formatUsd = (value: number) => usd.format(value);

const compact = new Intl.NumberFormat("ko-KR", { notation: "compact", maximumFractionDigits: 1 });
export const formatTokens = (value: number) => compact.format(value);

const hour = new Intl.DateTimeFormat("ko-KR", { timeZone: "Asia/Seoul", hour: "numeric", hour12: false });
const day = new Intl.DateTimeFormat("ko-KR", { timeZone: "Asia/Seoul", month: "numeric", day: "numeric" });
const dayUtc = new Intl.DateTimeFormat("ko-KR", { timeZone: "UTC", month: "numeric", day: "numeric" });

/** 하루는 한국 시각의 "14시", 일별 구간은 제공자가 UTC 날짜로 묶어 UTC 날짜 "12. 14."로 보인다 */
export function pointLabel(start: string, range: TokenRange) {
  const at = new Date(start);
  return range === "day" ? hour.format(at) : dayUtc.format(at);
}

export const seoulDay = (start: string) => day.format(new Date(start));

/** 0에서 시작하는 y축의 깔끔한 최댓값과 눈금 4개 */
export function axis(max: number): number[] {
  if (max <= 0) return [0, 1, 2, 3, 4];
  const rough = max / 4;
  const power = 10 ** Math.floor(Math.log10(rough));
  const step = [1, 2, 2.5, 5, 10].map((n) => n * power).find((n) => n >= rough) ?? 10 * power;
  return [0, 1, 2, 3, 4].map((index) => index * step);
}
