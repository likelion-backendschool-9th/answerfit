import "server-only";
import type { AiProvider, ProviderTokens, TokenOverview, TokenRange, UsagePoint } from "@/features/aitoken/types";
import { readStore, writeStore } from "./store";

const BUDGETS = "ai-token-budgets";
const SPENT: Record<AiProvider, number> = { anthropic: 42.18, openai: 17.6 };
const MODELS: Record<AiProvider, string[]> = { anthropic: ["claude-sonnet-5-5"], openai: ["gpt-5-mini"] };

/** 낮에 많이 쓰는 모양의 정해 둔 사용량. 실제 제공자 값이 아니다 */
function demoSeries(provider: AiProvider, range: TokenRange, now: Date): UsagePoint[] {
  const hourly = range === "day";
  const count = range === "day" ? 24 : range === "week" ? 7 : 10;
  const stepMs = (hourly ? 1 : range === "week" ? 24 : 72) * 3_600_000;
  const end = hourly ? Math.floor(now.getTime() / 3_600_000) * 3_600_000 : Math.floor(now.getTime() / 86_400_000 + 1) * 86_400_000;
  const scale = provider === "anthropic" ? 1 : 0.55;
  return Array.from({ length: count }, (_, index) => {
    const start = end - (count - index) * stepMs;
    const wave = hourly ? Math.max(0, Math.sin(((new Date(start).getUTCHours() + 9 - 7) / 24) * Math.PI * 2)) : 0.6 + 0.4 * Math.sin(index);
    const input = Math.round((hourly ? 42_000 : 600_000) * scale * (0.15 + wave) * (range === "month" ? 3 : 1));
    return { start: new Date(start).toISOString(), inputTokens: input, outputTokens: Math.round(input * 0.22) };
  });
}

export async function demoTokenOverview(range: TokenRange, now = new Date()): Promise<TokenOverview> {
  const budgets = await readStore<Record<string, number | null>>(BUDGETS, { anthropic: 100, openai: null });
  const providers: ProviderTokens[] = (["anthropic", "openai"] as const).map((provider) => {
    const budget = budgets[provider] ?? null;
    return {
      provider, label: provider === "anthropic" ? "Claude" : "GPT", models: MODELS[provider], quotaExhausted: false, connected: true,
      budgetUsd: budget, spentUsd: SPENT[provider], remainingUsd: budget === null ? null : Math.round((budget - SPENT[provider]) * 100) / 100,
      usageUnavailable: false, series: demoSeries(provider, range, now),
    };
  });
  return { range, providers };
}

export async function setDemoBudget(provider: AiProvider, usd: number | null) {
  await writeStore(BUDGETS, { ...(await readStore<Record<string, number | null>>(BUDGETS, { anthropic: 100, openai: null })), [provider]: usd });
}
