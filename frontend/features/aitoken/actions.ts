"use server";

import { refresh } from "next/cache";
import { ApiError, ApiNotConnectedError } from "@/lib/backend-http";
import { changeActiveProvider, changeBudget } from "./api";
import { readBudget } from "./rules";
import type { AiProvider } from "./types";

/** raw가 비어 있으면 예산을 지운다 */
export async function changeBudgetAction(provider: AiProvider, raw: string): Promise<{ error?: string }> {
  if (provider !== "anthropic" && provider !== "openai") return { error: "알 수 없는 AI 제공자예요." };
  const read = readBudget(raw);
  if ("error" in read) return { error: read.error };
  try {
    await changeBudget(provider, read.value);
  } catch (error) {
    if (error instanceof ApiNotConnectedError) return { error: "아직 연동되지 않은 API예요." };
    if (error instanceof ApiError) return { error: error.message };
    throw error;
  }
  refresh();
  return {};
}

export async function changeActiveProviderAction(provider: AiProvider): Promise<{ error?: string }> {
  if (provider !== "anthropic" && provider !== "openai") return { error: "알 수 없는 AI 제공자예요." };
  try {
    await changeActiveProvider(provider);
  } catch (error) {
    if (error instanceof ApiNotConnectedError) return { error: "아직 연동되지 않은 API예요." };
    if (error instanceof ApiError) return { error: error.message };
    throw error;
  }
  refresh();
  return {};
}
