import type { ProviderTokens } from "@/features/aitoken/types";

export type DashboardTone = "warning" | "danger";
export type DashboardFigure = { value: string; note: string; tone?: DashboardTone };

/** 예산을 이만큼 쓰면 주의로 보인다 */
const BUDGET_WARNING = 80;

const usd = (value: number) => `$${value.toFixed(2)}`;

/** 지금 쓰는 모델의 이번 달 예산 사용률 */
export function budgetFigure(providers: ProviderTokens[]): DashboardFigure {
  const active = providers.find((provider) => provider.active);
  if (!active) return { value: "—", note: "사용 중인 모델이 없어요", tone: "danger" };
  if (active.spentUsd === null) return { value: "—", note: `${active.label} 비용을 읽지 못했어요` };
  if (active.budgetUsd === null) return { value: usd(active.spentUsd), note: `${active.label} · 예산 없음` };
  const percent = Math.round((active.spentUsd / active.budgetUsd) * 100);
  const tone = percent >= 100 ? "danger" : percent >= BUDGET_WARNING ? "warning" : undefined;
  return { value: `${percent}%`, note: `${active.label} ${usd(active.spentUsd)} / ${usd(active.budgetUsd)}`, tone };
}

/** 0부터 시작하는 세로축. 눈금 간격은 1·2·5×10^n 중 가장 작은 것이고 건수라 1보다 작지 않다 */
export function axisTicks(max: number, count = 4): number[] {
  const raw = Math.max(max, 1) / count;
  const magnitude = 10 ** Math.floor(Math.log10(raw));
  const step = Math.max(1, [1, 2, 5, 10].map((unit) => unit * magnitude).find((value) => value >= raw) ?? raw);
  return Array.from({ length: count + 1 }, (_, index) => index * step);
}

/** 도넛 조각을 0~1 위치로. 값이 0인 조각은 그리지 않는다 */
export function donutSlices(values: number[]): { start: number; size: number }[] {
  const total = values.reduce((sum, value) => sum + value, 0);
  let start = 0;
  return values.map((value) => {
    const size = total === 0 ? 0 : value / total;
    const slice = { start, size };
    start += size;
    return slice;
  });
}

/** 날마다 그날까지 window일의 평균. 앞쪽은 있는 날만으로 낸다 */
export function movingAverage(values: number[], window = 7): number[] {
  return values.map((_, index) => {
    const part = values.slice(Math.max(0, index - window + 1), index + 1);
    return part.reduce((sum, value) => sum + value, 0) / part.length;
  });
}

/** 한국 날짜(YYYY-MM-DD)의 요일 한 글자 */
export const weekday = (day: string) => "일월화수목금토"[new Date(`${day}T00:00:00Z`).getUTCDay()];
