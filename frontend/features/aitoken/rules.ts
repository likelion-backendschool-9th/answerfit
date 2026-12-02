import type { AiProvider, DayUsage, TaskStat, TokenRange } from "./types";

export const RANGES: Record<TokenRange, string> = { week: "최근 7일", month: "최근 30일", quarter: "최근 90일" };
/** 백엔드와 같다 (docs/backend/aitoken/token-usage.md) */
export const BUDGET_MAX = 1_000_000;
/** 요청이 이보다 적으면 요청당 값이 흔들려 흐리게 보이고 "표본 적음"을 붙인다 */
export const MIN_SAMPLE = 30;

/** AI 서버의 LLMTask 값. 모르는 작업은 ID를 그대로 보인다 */
const TASK_LABELS: Record<string, string> = {
  competency_extraction: "역량 추출",
  exp_question_generation: "경험 질문 생성",
  turn_check: "경험·인성 턴 판정",
  cs_turn_evaluation: "CS 턴 평가",
  thread_evaluation: "스레드 평가",
  cs_feedback: "CS 피드백",
  experience_fit: "경험 적합도",
  question_answer: "모범 답안 생성",
};
export const taskLabel = (task: string) => TASK_LABELS[task] ?? task;

export function readRange(params: Record<string, string | string[] | undefined>): TokenRange {
  const value = params.range;
  return value === "month" || value === "quarter" ? value : "week";
}

export const rangeHref = (range: TokenRange) => (range === "week" ? "/admin/ai-tokens" : `/admin/ai-tokens?range=${range}`);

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
/** 건당 비용은 센트 아래까지 보이게 유효숫자 2자리로 쓴다 */
const smallUsd = new Intl.NumberFormat("en-US", { style: "currency", currency: "USD", maximumSignificantDigits: 2 });
export const formatSmallUsd = (value: number) => smallUsd.format(value);

const compact = new Intl.NumberFormat("ko-KR", { notation: "compact", maximumFractionDigits: 1 });
export const formatTokens = (value: number) => compact.format(value);
export const formatCount = (value: number) => value.toLocaleString("ko-KR");
/** 0.4%처럼 소수 한 자리. 0이면 "0%" */
export const formatRate = (part: number, whole: number) => `${whole === 0 ? 0 : Math.round((part / whole) * 1000) / 10}%`;

/** 요청이 없으면 null */
export const perRequest = (total: number, requests: number) => (requests === 0 ? null : total / requests);
export const tokensPerRequest = ({ requests, inputTokens, outputTokens }: TaskStat) => perRequest(inputTokens + outputTokens, requests);

/** 두 값이 다 있을 때 큰 쪽이 몇 % 더 쓰는지. 같으면 diff 0 */
export function compare(a: number | null, b: number | null): { more: "a" | "b"; diff: number } | null {
  if (a === null || b === null || a === 0 || b === 0) return null;
  return a >= b ? { more: "a", diff: Math.round((a / b - 1) * 100) } : { more: "b", diff: Math.round((b / a - 1) * 100) };
}

/** "2026-12-03" → "12/3" */
export const formatDay = (day: string) => `${Number(day.slice(5, 7))}/${Number(day.slice(8, 10))}`;

export type Period = { provider: AiProvider; from: string; to: string; days: number; requests: number };

/** 날짜별 요청을 같은 모델이 이어진 구간으로 묶는다. 요청 없는 날은 앞 구간(맨 앞이면 다음 구간)에 붙인다 */
export function periods(days: DayUsage[]): Period[] {
  const result: Period[] = [];
  let pending: string[] = [];
  for (const { day, requests } of days) {
    const entries = Object.entries(requests).filter(([, count]) => (count ?? 0) > 0) as [AiProvider, number][];
    const last = result.at(-1);
    if (entries.length === 0) {
      if (last) Object.assign(last, { to: day, days: last.days + 1 });
      else pending.push(day);
      continue;
    }
    // 하루에 둘 다 썼으면 요청이 많은 쪽으로 친다.
    const provider = entries.sort((a, b) => b[1] - a[1])[0][0];
    const count = entries.reduce((sum, [, value]) => sum + value, 0);
    if (last?.provider === provider) Object.assign(last, { to: day, days: last.days + 1, requests: last.requests + count });
    else result.push({ provider, from: pending[0] ?? day, to: day, days: pending.length + 1, requests: count });
    pending = [];
  }
  return result;
}
