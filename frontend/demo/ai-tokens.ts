import "server-only";
import type { AiProvider, DayUsage, ProviderTokens, ProviderUsage, TaskUsage, TokenOverview, TokenRange } from "@/features/aitoken/types";
import { readStore, writeStore } from "./store";

const BUDGETS = "ai-token-budgets";
const SPENT: Record<AiProvider, number> = { anthropic: 42.18, openai: 17.6 };
const ACTIVE = "ai-active-provider";
const MODELS: Record<AiProvider, string[]> = { anthropic: ["claude-haiku-5-5", "claude-sonnet-5-5"], openai: ["gpt-6-sol"] };
const DAYS: Record<TokenRange, number> = { week: 7, month: 30, quarter: 90 };
/** 작업마다 하루 요청 비율과 제공자별 요청당 입력·출력 토큰. 실제 값이 아니다 */
const TASKS: { task: string; share: number; tokens: Record<AiProvider, [number, number]> }[] = [
  { task: "turn_check", share: 0.42, tokens: { anthropic: [1500, 380], openai: [1420, 330] } },
  { task: "cs_turn_evaluation", share: 0.24, tokens: { anthropic: [1700, 400], openai: [1900, 500] } },
  { task: "exp_question_generation", share: 0.1, tokens: { anthropic: [7800, 2000], openai: [8600, 2600] } },
  { task: "thread_evaluation", share: 0.12, tokens: { anthropic: [8200, 2200], openai: [9900, 3000] } },
  { task: "question_answer", share: 0.08, tokens: { anthropic: [3300, 1000], openai: [3200, 900] } },
  { task: "competency_extraction", share: 0.04, tokens: { anthropic: [4200, 900], openai: [4600, 1100] } },
];
/** 1M 토큰당 입력·출력 달러로 비용을 지어낸다 */
const PRICE: Record<AiProvider, [number, number]> = { anthropic: [1.2, 6], openai: [1.5, 8] };

/** 90일 전부터 Claude를 쓰다가 40일 전부터 25일 동안 GPT로 바꿨다가 다시 Claude로 돌아온 정해 둔 사용량 */
function demoUsage(range: TokenRange, now: Date) {
  const days: DayUsage[] = [];
  const totals = new Map<AiProvider, ProviderUsage>();
  const tasks = new Map<string, TaskUsage>();
  for (let offset = DAYS[range] - 1; offset >= 0; offset--) {
    const day = new Date(now.getTime() + 9 * 3_600_000 - offset * 86_400_000).toISOString().slice(0, 10);
    const provider: AiProvider = offset >= 15 && offset < 40 ? "openai" : "anthropic";
    const requests = offset % 7 === 5 ? 0 : 90 + ((offset * 37) % 70);
    days.push({ day, requests: requests === 0 ? {} : { [provider]: requests } });
    if (requests === 0) continue;
    const total = totals.get(provider) ?? { provider, requests: 0, retried: 0, failed: 0, inputTokens: 0, outputTokens: 0, costUsd: 0 };
    total.requests += requests;
    total.retried += Math.round(requests * (provider === "openai" ? 0.048 : 0.023));
    total.failed += Math.round(requests * (provider === "openai" ? 0.011 : 0.004));
    for (const { task, share, tokens } of TASKS) {
      const count = Math.round(requests * share);
      const [input, output] = tokens[provider].map((value) => value * count);
      total.inputTokens += input;
      total.outputTokens += output;
      const row = tasks.get(task) ?? { task, providers: {} };
      const stat = row.providers[provider] ?? { requests: 0, inputTokens: 0, outputTokens: 0 };
      row.providers[provider] = { requests: stat.requests + count, inputTokens: stat.inputTokens + input, outputTokens: stat.outputTokens + output };
      tasks.set(task, row);
    }
    totals.set(provider, total);
  }
  const providers = (["anthropic", "openai"] as const).map((provider) => {
    const total = totals.get(provider) ?? { provider, requests: 0, retried: 0, failed: 0, inputTokens: 0, outputTokens: 0, costUsd: 0 };
    const [input, output] = PRICE[provider];
    return { ...total, costUsd: Math.round(((total.inputTokens * input + total.outputTokens * output) / 1_000_000) * 100) / 100 };
  });
  return { providers, tasks: [...tasks.values()], days };
}

export async function demoTokenOverview(range: TokenRange, now = new Date()): Promise<TokenOverview> {
  const budgets = await readStore<Record<string, number | null>>(BUDGETS, { anthropic: 100, openai: null });
  const active = await readStore<AiProvider>(ACTIVE, "anthropic");
  const providers: ProviderTokens[] = (["anthropic", "openai"] as const).map((provider) => {
    const budget = budgets[provider] ?? null;
    return {
      provider, label: provider === "anthropic" ? "Claude" : "GPT", models: MODELS[provider], quotaExhausted: false,
      keyConfigured: true, active: provider === active, connected: true,
      budgetUsd: budget, spentUsd: SPENT[provider], remainingUsd: budget === null ? null : Math.round((budget - SPENT[provider]) * 100) / 100,
      usageUnavailable: false,
    };
  });
  return { range, providers, usage: demoUsage(range, now) };
}

export async function setDemoActiveProvider(provider: AiProvider) {
  await writeStore(ACTIVE, provider);
}

export async function setDemoBudget(provider: AiProvider, usd: number | null) {
  await writeStore(BUDGETS, { ...(await readStore<Record<string, number | null>>(BUDGETS, { anthropic: 100, openai: null })), [provider]: usd });
}
