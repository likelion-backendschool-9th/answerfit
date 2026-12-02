/** 관리자 AI 토큰 관리 화면(#126). docs/backend/aitoken/token-usage.md */
export type TokenRange = "week" | "month" | "quarter";
export type AiProvider = "anthropic" | "openai";
/**
 * keyConfigured는 AI 서버에 그 제공자의 API 키가 있는지다(AI 서버에 닿지 못하면 false). active는 전체 기능에 쓰는 제공자인지다.
 * connected는 서버에 비용을 읽는 관리자 키가 있는지다. 키가 없거나 비용을 읽지 못하면(usageUnavailable) spentUsd가 비어 있다.
 * remainingUsd는 예산과 이번 달 비용이 모두 있을 때만 있고, 예산을 넘으면 음수다.
 */
export type ProviderTokens = {
  provider: AiProvider;
  label: string;
  models: string[];
  quotaExhausted: boolean;
  keyConfigured: boolean;
  active: boolean;
  connected: boolean;
  budgetUsd: number | null;
  spentUsd: number | null;
  remainingUsd: number | null;
  usageUnavailable: boolean;
};
/**
 * 기간 안에 AI 서버가 처리한 요청. requests는 작업 요청 수, retried는 첫 시도가 실패해 다시 부른 요청 수, failed는 끝내 실패한 요청 수다.
 * costUsd는 제공자가 집계한 기간 비용이고 관리자 키가 없거나 읽지 못하면 null이다.
 */
export type ProviderUsage = { provider: AiProvider; requests: number; retried: number; failed: number; inputTokens: number; outputTokens: number; costUsd: number | null };
export type TaskStat = { requests: number; inputTokens: number; outputTokens: number };
/** providers에는 그 작업을 처리한 제공자만 있다 */
export type TaskUsage = { task: string; providers: Partial<Record<AiProvider, TaskStat>> };
/** day는 한국 날짜(YYYY-MM-DD), requests에는 그날 요청이 있던 제공자만 있다 */
export type DayUsage = { day: string; requests: Partial<Record<AiProvider, number>> };
export type UsageReport = { providers: ProviderUsage[]; tasks: TaskUsage[]; days: DayUsage[] };
export type TokenOverview = { range: TokenRange; providers: ProviderTokens[]; usage: UsageReport };
