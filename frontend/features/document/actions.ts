"use server";
import { refresh } from "next/cache";
import { ApiError, ApiNotConnectedError } from "@/lib/backend-http";
import { analyzeGroup } from "./api";

export async function analyzeGroupAction(id: string): Promise<{ error?: string }> {
  try { await analyzeGroup(id); }
  catch (error) {
    if (error instanceof ApiNotConnectedError) return { error: "문서 분석 API가 아직 연결되지 않았어요." };
    return { error: error instanceof ApiError ? error.message : "분석을 시작하지 못했어요. 다시 시도해 주세요." };
  }
  refresh(); return {};
}
