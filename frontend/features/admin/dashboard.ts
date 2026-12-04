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
