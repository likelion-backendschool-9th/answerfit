import "server-only";
import { demoTokenOverview, setDemoActiveProvider, setDemoBudget } from "@/demo/ai-tokens";
import { getDataMode } from "@/demo/mode";
import { requireAdmin } from "@/features/session/guard";
import { getAccessToken } from "@/features/session/session";
import { callBackend } from "@/lib/backend-http";
import type { AiProvider, TokenOverview, TokenRange } from "./types";

const call = async <T>(path: string, method = "GET", body?: object) => callBackend<T>(`/api/v1/admin/ai-tokens${path}`, { method, body, token: await getAccessToken() });

/** 모든 데이터 함수가 부른다. 화면의 확인을 믿지 않는다 */
async function inMock() {
  await requireAdmin();
  return (await getDataMode()) === "mock";
}

export async function getTokenOverview(range: TokenRange): Promise<TokenOverview> {
  return (await inMock()) ? demoTokenOverview(range) : call<TokenOverview>(`?range=${range}`);
}

/** usd가 null이면 예산을 지운다 */
export async function changeBudget(provider: AiProvider, usd: number | null) {
  if (await inMock()) await setDemoBudget(provider, usd);
  else await call(`/${provider}/budget`, "PUT", { monthlyBudgetUsd: usd });
}

/** 전체 기능에 쓸 LLM 제공자. 백엔드가 AI 서버의 API 키 여부를 다시 확인한다 */
export async function changeActiveProvider(provider: AiProvider) {
  if (await inMock()) await setDemoActiveProvider(provider);
  else await call("/active-provider", "PUT", { provider });
}
