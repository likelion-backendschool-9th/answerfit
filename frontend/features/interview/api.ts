import "server-only";
import { listDemoGroups, removeDemoGroup, renameDemoGroup } from "@/demo/documents";
import { analyzeDemoAnswer, createDemoInterview, demoProgress, findDemoInterview, findDemoResult, finishDemoInterview, listDemoRecords, renameDemoInterview } from "@/demo/interview";
import { getDataMode } from "@/demo/mode";
import { findDemoPt, saveDemoMemo, selectDemoArticle, startDemoPresentation } from "@/demo/pt";
import { requireMember } from "@/features/session/guard";
import { getAccessToken } from "@/features/session/session";
import { ApiError, callBackend } from "@/lib/backend-http";
import { analysisAt, type AnalysisProgress } from "./analysis";
import type { InterviewRecord } from "./records";
import type { ResultState } from "./result";
import type { AnswerInput, DocumentGroup, Interview, InterviewSetup, PtState, Question } from "./types";

const call = async <T>(path: string, body?: object) => callBackend<T>(path, { method: body ? "POST" : "GET", body, token: await getAccessToken() });

const interviewPath = (id: string) => `/api/v1/interviews/${encodeURIComponent(id)}`;

async function orNull<T>(request: Promise<T>): Promise<T | null> {
  try {
    return await request;
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) return null;
    throw error;
  }
}

export async function getDocumentGroups(): Promise<DocumentGroup[]> {
  await requireMember();
  if ((await getDataMode()) === "mock") return listDemoGroups();
  return call("/api/v1/document-groups");
}

export async function createInterview(setup: InterviewSetup): Promise<string> {
  await requireMember();
  if ((await getDataMode()) === "mock") return createDemoInterview(setup);
  return (await call<{ id: string }>("/api/v1/interviews", setup)).id;
}

export async function getInterview(id: string): Promise<Interview | null> {
  await requireMember();
  if ((await getDataMode()) === "mock") return findDemoInterview(id);
  return orNull(call<Interview>(interviewPath(id)));
}

/** 꼬리 질문이 필요하면 돌려준다. 음성을 올리는 방식은 미확정이라 아직 보내지 않는다 */
export async function submitAnswer({ interviewId, questionId, seconds, gazeScore }: AnswerInput): Promise<Question | null> {
  await requireMember();
  if ((await getDataMode()) === "mock") return analyzeDemoAnswer({ interviewId, questionId, seconds, gazeScore });
  const path = `${interviewPath(interviewId)}/questions/${encodeURIComponent(questionId)}/answer`;
  return (await call<{ followUp: Question | null }>(path, { seconds, gazeScore })).followUp;
}

/** PT 진행 상태. PT가 아니거나 없는 면접이면 null */
export async function getPtState(id: string): Promise<PtState | null> {
  await requireMember();
  if ((await getDataMode()) === "mock") return findDemoPt(id);
  return orNull(call<PtState>(`${interviewPath(id)}/pt`));
}

/** 준비 시간이 지난 뒤에 고르면 서버가 바로 발표를 시작한다 */
export async function selectPtArticle(id: string, articleId: string) {
  await requireMember();
  if ((await getDataMode()) === "mock") return selectDemoArticle(id, articleId);
  await call(`${interviewPath(id)}/pt/article`, { articleId });
}

export async function savePtMemo(id: string, memo: string) {
  await requireMember();
  if ((await getDataMode()) === "mock") return saveDemoMemo(id, memo);
  // 204라 본문이 없다
  await callBackend(`${interviewPath(id)}/pt/memo`, { method: "PUT", body: { memo }, token: await getAccessToken(), responseFormat: "plain" });
}

/** 이미 시작했으면 처음 마감 시각을 그대로 준다 */
export async function startPtPresentation(id: string): Promise<PtState> {
  await requireMember();
  if ((await getDataMode()) === "mock") return startDemoPresentation(id);
  return call<PtState>(`${interviewPath(id)}/pt/presentation`, {});
}

export async function finishInterview(id: string) {
  await requireMember();
  if ((await getDataMode()) === "mock") return finishDemoInterview(id);
  await call(`${interviewPath(id)}/finish`, {});
}

/** 끝나지 않았거나 없는 면접이면 null */
export async function getProgress(id: string): Promise<AnalysisProgress | null> {
  await requireMember();
  if ((await getDataMode()) === "mock") return demoProgress(id);
  const progress = await orNull(call<{ percent: number; total: number; failed?: boolean }>(`${interviewPath(id)}/analysis`));
  return progress && analysisAt(progress.percent, progress.total, progress.failed ?? false);
}

/** 분석에 실패한 면접을 다시 분석한다. 예시 면접은 실패하지 않는다 */
export async function retryAnalysis(id: string) {
  await requireMember();
  if ((await getDataMode()) === "mock") return;
  await call(`${interviewPath(id)}/analysis/retry`, {});
}

export async function getResult(id: string): Promise<ResultState | null> {
  await requireMember();
  if ((await getDataMode()) === "mock") return findDemoResult(id);
  return orNull(call<ResultState>(`${interviewPath(id)}/result`));
}

/** 바꾸지 못하면 false */
export async function renameInterview(id: string, title: string): Promise<boolean> {
  await requireMember();
  if ((await getDataMode()) === "mock") return renameDemoInterview(id, title);
  await call(`${interviewPath(id)}/title`, { title });
  return true;
}

/** 끝난 면접의 기록. 최신순 */
export async function getRecords(): Promise<InterviewRecord[]> {
  await requireMember();
  if ((await getDataMode()) === "mock") return listDemoRecords();
  return call("/api/v1/interviews/records");
}

/** 제목에 검색어나 그 비슷한 말(동의어·한영 자판·오타)이 든 기록 ID. 데모는 서버가 없어 null을 준다 */
export async function searchRecordIds(keyword: string): Promise<{ ids: ReadonlySet<string>; interpretedKeyword: string | null } | null> {
  await requireMember();
  if ((await getDataMode()) === "mock") return null;
  const hits = await call<{ ids: string[]; interpretedKeyword: string | null }>(`/api/v1/interviews/records/search?${new URLSearchParams({ q: keyword })}`);
  return { ids: new Set(hits.ids), interpretedKeyword: hits.interpretedKeyword };
}

const groupPath = (id: string) => `/api/v1/document-groups/${encodeURIComponent(id)}`;
const hasGroup = async (id: string) => (await getDocumentGroups()).some((group) => group.id === id);

/** 내 서류 그룹이 아니면 false */
export async function renameGroup(id: string, name: string): Promise<boolean> {
  if (!(await hasGroup(id))) return false;
  if ((await getDataMode()) === "mock") await renameDemoGroup(id, name);
  else await call(`${groupPath(id)}/name`, { name });
  return true;
}

export async function removeGroup(id: string): Promise<boolean> {
  if (!(await hasGroup(id))) return false;
  if ((await getDataMode()) === "mock") await removeDemoGroup(id);
  else await callBackend(groupPath(id), { method: "DELETE", token: await getAccessToken() });
  return true;
}
