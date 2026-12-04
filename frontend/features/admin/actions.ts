"use server";

import { refresh } from "next/cache";
import { todayInSeoul } from "@/features/interview/setup";
import { ApiError, ApiNotConnectedError } from "@/lib/backend-http";
import { approve, changeInterviewLimit, generateAnswer, getCategories, grantAdmin, regenerateAnswer, sendAdminMessage, sendMessage, reject, release, removeBank, restoreQuestion, revokeAdmin, saveBank, settleReports, suspend, type RemoveResult } from "./api";
import { cleanDraft, draftErrors, messageError, moderationReasonError, readInterviewLimit, releaseOn, suspendError, type DraftErrors, type SuspendPeriod } from "./rules";
import type { ActionResult, BankQuestion, QuestionDraft, ReportAction } from "./types";

function messageOf(error: unknown) {
  if (error instanceof ApiNotConnectedError) return "아직 연동되지 않은 API예요.";
  if (error instanceof ApiError) return error.message;
  throw error;
}

async function attempt(run: () => Promise<boolean>, denied: string): Promise<ActionResult> {
  try {
    if (!(await run())) return { error: denied };
  } catch (error) {
    return { error: messageOf(error) };
  }
  refresh();
  return {};
}

const NO_QUESTION = "질문을 찾지 못했어요. 이미 처리됐을 수 있어요.";
/** 다른 관리자나 작성자가 먼저 바꿨다(BACKEND-BUSINESS-303·305) */
const CHANGED = ["BACKEND-BUSINESS-303", "BACKEND-BUSINESS-305"];

/** 먼저 바뀐 질문이면 입력은 그대로 두고 다시 불러오도록 안내한다 */
function conflictOf(error: unknown) {
  if (error instanceof ApiError && error.code && CHANGED.includes(error.code)) return `${error.message} 화면을 새로고침해 최신 내용을 확인해 주세요.`;
  return messageOf(error);
}

async function run(work: () => Promise<unknown>): Promise<ActionResult> {
  try {
    await work();
  } catch (error) {
    return { error: conflictOf(error) };
  }
  refresh();
  return {};
}

/** before가 없으면 등록이다 */
export async function saveBankAction(before: BankQuestion | null, raw: QuestionDraft): Promise<ActionResult & { errors?: DraftErrors }> {
  const draft = cleanDraft(raw);
  const errors = draftErrors(draft, await getCategories());
  if (Object.keys(errors).length > 0) return { errors };
  return run(() => saveBank(before, draft));
}

/** 하나씩 지운다. 일부가 실패하면 지운 것과 못 지운 것을 함께 알린다 */
export async function removeBankAction(ids: string[]): Promise<ActionResult> {
  if (ids.length === 0) return { error: NO_QUESTION };
  let result: RemoveResult;
  try {
    result = await removeBank(ids);
  } catch (error) {
    return { error: messageOf(error) };
  }
  refresh();
  if (result.failed.length === 0) return {};
  const reasons = [...new Set(result.failed.map(({ message }) => message))].join(" ");
  return { error: `${result.removed.length}개를 지웠고 ${result.failed.length}개는 지우지 못했어요. ${reasons}` };
}

export async function restoreAction(id: string): Promise<ActionResult> {
  return run(() => restoreQuestion(id));
}

export async function regenerateAction(id: string): Promise<ActionResult> {
  return run(() => regenerateAnswer(id));
}

export async function generateAnswerAction(text: string): Promise<{ answer: string; keywords: string[] } | { error: string }> {
  if (!text.trim()) return { error: "질문을 먼저 써 주세요." };
  try {
    return await generateAnswer(text.trim());
  } catch (error) {
    return { error: messageOf(error) };
  }
}

export async function approveAction(id: string, revision: string): Promise<ActionResult> {
  return run(() => approve(id, revision));
}

export async function rejectAction(id: string, revision: string, rawReason: string): Promise<ActionResult> {
  const problem = moderationReasonError(rawReason);
  if (problem) return { error: problem };
  return run(() => reject(id, revision, rawReason.trim()));
}

/** 고른 처리 대기 신고만 조치한다 */
export async function settleReportsAction(questionId: string, reportIds: string[], action: ReportAction, rawReason: string): Promise<ActionResult> {
  if (!["HIDE", "DISMISS", "DELETE"].includes(action)) return { error: "처리 방법을 골라 주세요." };
  if (reportIds.length === 0) return { error: "처리할 신고를 골라 주세요." };
  const problem = moderationReasonError(rawReason);
  if (problem) return { error: problem };
  return run(() => settleReports(questionId, reportIds, action, rawReason.trim()));
}

export async function suspendAction(id: string, period: string, rawReason: string): Promise<ActionResult> {
  const reason = rawReason.trim();
  const problem = suspendError(period, reason);
  if (problem) return { error: problem };
  const releaseDay = releaseOn(period as SuspendPeriod, todayInSeoul(new Date()));
  return attempt(() => suspend(id, { releaseOn: releaseDay, reason }), "이미 정지됐거나 없는 회원이에요.");
}

export async function releaseAction(id: string): Promise<ActionResult> {
  return attempt(() => release(id), "정지된 회원이 아니에요.");
}

/** unlimited면 무제한으로 둔다. 아니고 raw가 비어 있으면 기본값으로 돌린다 */
export async function changeInterviewLimitAction(id: string, raw: string, unlimited = false): Promise<ActionResult> {
  if (unlimited) return attempt(() => changeInterviewLimit(id, "unlimited"), "회원을 찾지 못했어요.");
  const read = readInterviewLimit(raw);
  if ("error" in read) return { error: read.error };
  return attempt(() => changeInterviewLimit(id, read.value), "회원을 찾지 못했어요.");
}

/** 빈 이메일은 보내지 않는다. 나머지 거절(없는 회원, 이미 관리자, 정지된 회원)은 서버 문장을 보인다 */
export async function grantAdminAction(email: string): Promise<ActionResult> {
  if (typeof email !== "string" || !email.trim()) return { error: "관리자로 지정할 회원의 이메일을 써 주세요." };
  return attempt(async () => {
    await grantAdmin(email.trim());
    return true;
  }, "");
}

export async function revokeAdminAction(id: string): Promise<ActionResult> {
  return attempt(async () => {
    await revokeAdmin(id);
    return true;
  }, "");
}

/** 서버와 같은 규칙으로 먼저 거른다. 회원 전체에게 보낸다 */
export async function sendMessageAction(content: string): Promise<ActionResult> {
  const error = typeof content === "string" ? messageError(content) : "메시지를 써 주세요.";
  if (error) return { error };
  return attempt(async () => {
    await sendMessage(content.trim());
    return true;
  }, "");
}

export async function sendAdminMessageAction(id: string, content: string): Promise<ActionResult> {
  const error = typeof content === "string" ? messageError(content) : "메시지를 써 주세요.";
  if (error) return { error };
  return attempt(async () => {
    await sendAdminMessage(id, content.trim());
    return true;
  }, "");
}
