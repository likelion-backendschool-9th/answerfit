/** 관리자 AI 토큰 관리 화면(#126). docs/backend/aitoken/token-usage.md */
export type TokenRange = "day" | "week" | "month";
export type AiProvider = "anthropic" | "openai";
/** start는 구간 시작 시각(ISO, UTC) */
export type UsagePoint = { start: string; inputTokens: number; outputTokens: number };
/**
 * connected는 서버에 관리자 키가 있는지다. 키가 없거나 사용량을 읽지 못하면(usageUnavailable) spentUsd와 series가 비어 있다.
 * remainingUsd는 예산과 이번 달 비용이 모두 있을 때만 있고, 예산을 넘으면 음수다.
 */
export type ProviderTokens = {
  provider: AiProvider;
  label: string;
  models: string[];
  quotaExhausted: boolean;
  connected: boolean;
  budgetUsd: number | null;
  spentUsd: number | null;
  remainingUsd: number | null;
  usageUnavailable: boolean;
  series: UsagePoint[];
};
export type TokenOverview = { range: TokenRange; providers: ProviderTokens[] };
