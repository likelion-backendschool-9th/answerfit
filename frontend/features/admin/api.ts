import "server-only";
import { demoMemberSummary, listDemoMembers, releaseDemoMember, setDemoInterviewLimit, suspendDemoMember } from "@/demo/members";
import { grantDemoAdmin, listDemoAdmins, revokeDemoAdmin } from "@/demo/admins";
import { listDemoMessages, sendDemoAdminMessage, sendDemoMessage } from "@/demo/admin-messages";
import { listDemoAuditLogs } from "@/demo/audit-logs";
import { listDemoErrorLogs } from "@/demo/error-logs";
import { getDataMode } from "@/demo/mode";
import { demoQuestionStats } from "@/demo/question-stats";
import { demoUsage, demoUsageSummary } from "@/demo/usage";
import { approveDemoQuestion, generatedAnswer, listDemoBank, listDemoPending, listDemoReports, regenerateDemoAnswer, removeDemoBank, removeDemoQuestion, restoreDemoQuestion, saveDemoBank, settleDemoReport } from "@/demo/question";
import { requireAdmin } from "@/features/session/guard";
import { getAccessToken } from "@/features/session/session";
import { toQuestionCategories, type CategoryResponse } from "@/features/question/read-model";
import { todayInSeoul } from "@/features/interview/setup";
import { ApiError, callBackend } from "@/lib/backend-http";
import { AUDIT_LOG_PAGE_SIZE, BANK_PAGE_SIZE, changedFields, ERROR_LOG_PAGE_SIZE, KIND_NAME, LIST_LIMIT, MOCK_CATEGORIES, reasonLabel, searchAuditLogs, searchBank, searchErrorLogs, sortReasons, type AuditLogQuery, type BankQuery, type ErrorLogQuery, type LimitSetting } from "./rules";
import type { TokenRange } from "@/features/aitoken/types";
import type { AdminAccount, AdminCategories, AdminMessage, AdminMember, AnswerState, AuditLogPage, BankPage, BankQuestion, ErrorLog, ErrorLogPage, MemberSummary, PendingQuestion, QuestionCounts, QuestionDraft, QuestionStat, ReportAction, ReportedQuestion, ReportStatus, StatsKind, Suspension, UsageDay, UsageSummary } from "./types";
import { RANGE_DAYS } from "./usage";

const call = async <T>(path: string, method = "GET", body?: object) => callBackend<T>(`/api/v1/admin${path}`, { method, body, token: await getAccessToken() });
const segment = encodeURIComponent;

/** 모든 데이터 함수가 부른다. 화면의 확인을 믿지 않는다 */
async function inMock() {
  await requireAdmin();
  return (await getDataMode()) === "mock";
}

// ---------- 문제은행 (docs/backend/question/admin-question-contracts.md) ----------

type Major = "CS" | "PERSONALITY";
type AdminItem = {
  id: string; code: string; revision: string; major: Major; category: { id: string; name: string } | null;
  content: string; modelAnswer: string | null; hint: string | null; keywords: string[]; source: "ADMIN" | "USER";
  author: { id: string; nickname: string; email: string | null } | null; status: "PENDING" | "APPROVED" | "REJECTED" | "HIDDEN";
  modelAnswerStatus: "PENDING" | "DONE" | "FAILED" | null; likeCount: number; createdAt: string; updatedAt: string;
  capabilities: { canRestore: boolean; canRegenerate: boolean };
};
type AdminQuestions = {
  items: AdminItem[]; totalCount: number; page: number; pageSize: number; totalPages: number;
  counts: { bank: number; pending: number; bankByMajor: Record<string, number> };
  interpretedKeyword?: string | null;
};
type ReportGroupDto = {
  questionId: string; code: string; content: string; questionStatus: AdminItem["status"]; deletedAt: string | null;
  pendingCount: number; reportCount: number; latestReportedAt: string; reasonCounts: Record<string, number>;
};
type ReportEntryDto = { id: string; reasonType: string; detail: string | null; status: "PENDING" | "ACCEPTED" | "DISMISSED"; createdAt: string };
type ReportsDto = {
  items: ReportGroupDto[]; totalCount: number; counts: { pendingQuestionCount: number };
  detail: { entries: ReportEntryDto[] } | null;
};

const KIND = { CS: "cs", PERSONALITY: "personality" } as const;
const MAJOR = { cs: "CS", personality: "PERSONALITY" } as const;
const ANSWER: Record<string, AnswerState> = { DONE: "ready", PENDING: "generating", FAILED: "failed" };
const query = (values: Record<string, string | number | null | undefined>) => {
  const params = new URLSearchParams();
  for (const [name, value] of Object.entries(values)) if (value !== null && value !== undefined && value !== "") params.set(name, String(value));
  return params.toString();
};

function toBankQuestion(item: AdminItem): BankQuestion {
  const kind = KIND[item.major];
  return {
    id: item.id, code: item.code, revision: item.revision, kind, categoryId: item.category?.id ?? null,
    category: item.category?.name ?? KIND_NAME[kind], text: item.content,
    answerState: item.modelAnswerStatus ? ANSWER[item.modelAnswerStatus] : item.modelAnswer ? "ready" : "none",
    hidden: item.status === "HIDDEN",
    // 작성자 닉네임이 없다고 관리자 출처로 보지 않는다
    source: item.source === "USER" ? (item.author?.nickname ?? "탈퇴한 회원") : null,
    likes: item.likeCount, updatedOn: todayInSeoul(new Date(item.updatedAt)), answer: item.modelAnswer ?? "", hint: item.hint ?? "",
    keywords: item.keywords, canRestore: item.capabilities.canRestore, canRegenerate: item.capabilities.canRegenerate,
  };
}

function toReport(group: ReportGroupDto, entries: ReportEntryDto[]): ReportedQuestion {
  const status: ReportStatus = group.deletedAt ? "deleted" : group.pendingCount > 0 ? "waiting" : group.questionStatus === "HIDDEN" ? "hidden" : "closed";
  return {
    id: group.questionId, code: group.code, text: group.content, status, pendingCount: group.pendingCount, reportCount: group.reportCount,
    latestAt: group.latestReportedAt, reasons: sortReasons(group.reasonCounts),
    entries: entries.map((entry) => ({ id: entry.id, reason: reasonLabel(entry.reasonType), detail: entry.detail ?? "", at: entry.createdAt, pending: entry.status === "PENDING" })),
  };
}

const questionPath = (id: string) => `/questions/${segment(id)}`;

/** CS·인성 분류. 실제 API는 공통 카테고리 API의 ID와 이름을 쓴다 */
export async function getCategories(): Promise<AdminCategories> {
  if (await inMock()) return MOCK_CATEGORIES;
  const groups = toQuestionCategories(await callBackend<CategoryResponse>("/api/v1/categories", { token: await getAccessToken(), responseFormat: "plain" }));
  const of = (kind: "cs" | "personality") => groups.find((group) => group.kind === kind)?.categories.map(({ id, name }) => ({ id, name })) ?? [];
  return { cs: of("cs"), personality: of("personality") };
}

/** 탭과 분류 버튼의 건수. 필터 전 서버 집계를 쓴다 */
export async function getQuestionCounts(): Promise<QuestionCounts> {
  if (await inMock()) {
    const [bank, pending, reports] = await Promise.all([listDemoBank(), listDemoPending(), listDemoReports()]);
    const of = (kind: string) => bank.filter((question) => question.kind === kind).length;
    return { bank: bank.length, cs: of("cs"), personality: of("personality"), pending: pending.length, reports: reports.filter(({ status }) => status === "waiting").length };
  }
  const [questions, reports] = await Promise.all([call<AdminQuestions>(`/questions?${query({ pageSize: 1 })}`), call<ReportsDto>(`/question-reports?${query({ pageSize: 1 })}`)]);
  const { bank, pending, bankByMajor } = questions.counts;
  return { bank, cs: bankByMajor.CS ?? 0, personality: bankByMajor.PERSONALITY ?? 0, pending, reports: reports.counts.pendingQuestionCount };
}

/** 메뉴에 보여 줄, 처리할 일의 개수 */
export async function getTodoCount(): Promise<number> {
  const { pending, reports } = await getQuestionCounts();
  return pending + reports;
}

/** 서버가 거르고 나눈 한 쪽. 받은 쪽을 다시 거르거나 자르지 않는다 */
export async function getBankPage(bankQuery: BankQuery): Promise<BankPage> {
  if (await inMock()) return searchBank(await listDemoBank(), bankQuery);
  const result = await call<AdminQuestions>(`/questions?${query({
    major: bankQuery.kind && MAJOR[bankQuery.kind], categoryId: bankQuery.category, keyword: bankQuery.keyword, page: bankQuery.page, pageSize: BANK_PAGE_SIZE,
  })}`);
  const from = result.totalCount === 0 ? 0 : (result.page - 1) * result.pageSize + 1;
  return { items: result.items.map(toBankQuestion), total: result.totalCount, page: result.page, pages: result.totalPages, from, to: from === 0 ? 0 : from + result.items.length - 1,
    interpretedKeyword: result.interpretedKeyword ?? null };
}

/** 승인을 기다리는 사용자 CS 질문. 최근 것부터 LIST_LIMIT개를 받고, 전체 수(total)를 함께 준다 */
export async function getPending(): Promise<{ items: PendingQuestion[]; total: number }> {
  if (await inMock()) return whole(await listDemoPending());
  const result = await call<AdminQuestions>(`/questions?${query({ major: "CS", source: "USER", status: "PENDING", sort: "LATEST", pageSize: LIST_LIMIT })}`);
  return { total: result.totalCount, items: result.items.map((item) => ({
    id: item.id, code: item.code, revision: item.revision, category: item.category?.name ?? "CS", text: item.content,
    nickname: item.author?.nickname ?? "탈퇴한 회원", email: item.author?.email ?? "", createdAt: item.createdAt, similar: null,
  })) };
}

/** 질문별 신고 묶음(최근 신고 순, LIST_LIMIT개까지)과 전체 묶음 수. selected 질문은 개별 신고까지 채운다 */
export async function getReports(selected: string | null): Promise<{ items: ReportedQuestion[]; total: number }> {
  if (await inMock()) return whole(await listDemoReports());
  const list = await call<ReportsDto>(`/question-reports?${query({ status: "ALL", pageSize: LIST_LIMIT })}`);
  const target = list.items.find((group) => group.questionId === selected) ?? list.items.find((group) => group.pendingCount > 0) ?? list.items[0];
  const detail = target ? await call<ReportsDto>(`/question-reports?${query({ questionId: target.questionId, entryPageSize: 100 })}`) : null;
  return { total: list.totalCount, items: list.items.map((group) => toReport(group, group === target ? (detail?.detail?.entries ?? []) : [])) };
}

/** 목업은 전부 준다 */
const whole = <T,>(items: T[]) => ({ items, total: items.length });

/** before가 없으면 등록이다. 수정은 바뀐 칸만 조회한 버전과 함께 보낸다. 바뀐 것이 없으면 아무것도 보내지 않는다 */
export async function saveBank(before: BankQuestion | null, draft: QuestionDraft): Promise<boolean> {
  if (await inMock()) {
    await saveDemoBank(before?.id ?? null, draft);
    return true;
  }
  if (!before) {
    await call("/questions", "POST", { major: MAJOR[draft.kind], categoryId: draft.categoryId || null, content: draft.text, modelAnswer: draft.answer, hint: draft.hint || null, keywords: draft.keywords });
    return true;
  }
  const changed = changedFields(before, draft);
  if (Object.keys(changed).length > 0) await call(questionPath(before.id), "PATCH", { action: "UPDATE", expectedRevision: before.revision, ...changed });
  return true;
}

export type RemoveResult = { removed: string[]; failed: { id: string; message: string }[] };

/** 하나씩 차례로 지운다. 일부가 실패해도 나머지는 계속하고 결과를 그대로 돌려준다 */
export async function removeBank(ids: string[]): Promise<RemoveResult> {
  if (await inMock()) {
    await removeDemoBank(ids);
    return { removed: ids, failed: [] };
  }
  const result: RemoveResult = { removed: [], failed: [] };
  for (const id of ids) {
    try {
      await call(questionPath(id), "DELETE");
      result.removed.push(id);
    } catch (error) {
      if (!(error instanceof ApiError)) throw error;
      result.failed.push({ id, message: error.message });
    }
  }
  return result;
}

/** 숨긴 질문을 다시 공개한다. 신고는 끝내지 않는다 */
export async function restoreQuestion(id: string) {
  if (await inMock()) return restoreDemoQuestion(id);
  await call(questionPath(id), "PATCH", { action: "RESTORE" });
}

/** 모범답안을 AI로 다시 만든다. AI가 연결되지 않았으면 서버가 503으로 알린다 */
export async function regenerateAnswer(id: string) {
  if (await inMock()) return regenerateDemoAnswer(id);
  await call(questionPath(id), "PATCH", { action: "REGENERATE_ANSWER" });
}

/** 저장 전에 AI 초안을 미리 만드는 경로는 계약에 없다. 실제 API에서는 준비 중으로 알린다 */
export async function generateAnswer(text: string): Promise<{ answer: string; keywords: string[] }> {
  if (!(await inMock())) throw new ApiError(501, "NOT_READY", "AI 초안 만들기는 아직 준비 중이에요. 저장한 뒤 'AI로 다시 만들기'를 써 주세요.");
  await new Promise((resolve) => setTimeout(resolve, 1500));
  return generatedAnswer(text);
}

export async function approve(id: string, revision: string) {
  if (await inMock()) return approveDemoQuestion(id);
  await call(`${questionPath(id)}/review`, "PATCH", { decision: "APPROVE", expectedRevision: revision });
}

export async function reject(id: string, revision: string, reason: string) {
  if (await inMock()) return removeDemoQuestion(id);
  await call(`${questionPath(id)}/review`, "PATCH", { decision: "REJECT", expectedRevision: revision, reason });
}

/** 고른 처리 대기 신고만 조치한다. 고르지 않은 신고와 그 뒤에 들어온 신고는 그대로 둔다 */
export async function settleReports(questionId: string, reportIds: string[], action: ReportAction, reason: string) {
  if (await inMock()) return settleDemoReport(questionId, action);
  await call(`/question-reports/${segment(reportIds[0])}`, "PATCH", { action, reportIds, reason });
}

export async function getMembers(): Promise<AdminMember[]> {
  return (await inMock()) ? listDemoMembers() : call("/members");
}

export async function getMemberSummary(): Promise<MemberSummary> {
  return (await inMock()) ? demoMemberSummary() : call("/members/summary");
}

const findMember = async (id: string) => (await getMembers()).find((member) => member.id === id);

/** 없거나 이미 정지된 회원이면 false */
export async function suspend(id: string, suspension: Suspension): Promise<boolean> {
  const member = await findMember(id);
  if (!member || member.suspension) return false;
  if (await inMock()) await suspendDemoMember(id, suspension);
  else await call(`/members/${segment(id)}/suspension`, "PUT", suspension);
  return true;
}

export async function release(id: string): Promise<boolean> {
  const member = await findMember(id);
  if (!member?.suspension) return false;
  if (await inMock()) await releaseDemoMember(id);
  else await call(`/members/${segment(id)}/suspension`, "DELETE");
  return true;
}

/** 없는 회원이면 false. setting이 null이면 기본값, "unlimited"면 무제한 */
export async function changeInterviewLimit(id: string, setting: LimitSetting): Promise<boolean> {
  if (!(await findMember(id))) return false;
  if (await inMock()) await setDemoInterviewLimit(id, setting);
  else await call(`/members/${segment(id)}/interview-limit`, "PUT", setting === "unlimited" ? { unlimited: true } : { interviewLimit: setting });
  return true;
}

// ---------- 관리자 계정 (docs/backend/user/admin-roles.md) ----------

export async function getAdmins(): Promise<AdminAccount[]> {
  return (await inMock()) ? listDemoAdmins() : call("/admins");
}

/** 거절은 서버 문장(ApiError)으로 온다 */
export async function grantAdmin(email: string) {
  if (await inMock()) await grantDemoAdmin(email);
  else await call("/admins", "POST", { email });
}

export async function revokeAdmin(id: string) {
  if (await inMock()) await revokeDemoAdmin(id);
  else await call(`/admins/${segment(id)}`, "DELETE");
}

// ---------- 관리자 메시지 (docs/backend/notification/admin-message.md) ----------

/** 회원 전체에게 보낸 최근 20개, 최신순 */
export async function getMessages(): Promise<AdminMessage[]> {
  return (await inMock()) ? listDemoMessages() : call("/messages");
}

/** 거절은 서버 문장(ApiError)으로 온다 */
export async function sendMessage(content: string) {
  if (await inMock()) await sendDemoMessage(content);
  else await call("/messages", "POST", { content });
}

export async function sendAdminMessage(id: string, content: string) {
  if (await inMock()) await sendDemoAdminMessage(id);
  else await call(`/admins/${segment(id)}/messages`, "POST", { content });
}

type ErrorLogResponse ={ items: (Omit<ErrorLog, "id"> & { id: number })[]; page: number; pageSize: number; totalCount: number; totalPages: number };

/** 서버가 거르고 나눈 한 쪽. 서버는 14일 동안의 경고·오류를 보관한다 */
export async function getErrorLogs(logQuery: ErrorLogQuery): Promise<ErrorLogPage> {
  if (await inMock()) return searchErrorLogs(await listDemoErrorLogs(), logQuery);
  const result = await call<ErrorLogResponse>(`/error-logs?${query({
    level: logQuery.level, source: logQuery.source, from: logQuery.since, to: logQuery.until, page: logQuery.page, pageSize: ERROR_LOG_PAGE_SIZE,
  })}`);
  const from = result.totalCount === 0 ? 0 : (result.page - 1) * result.pageSize + 1;
  return { items: result.items.map((item) => ({ ...item, id: String(item.id) })), total: result.totalCount, page: result.page, pages: result.totalPages, from, to: from === 0 ? 0 : from + result.items.length - 1 };
}

type AuditLogResponse = { items: AuditLogPage["items"]; page: number; pageSize: number; totalCount: number; totalPages: number };

/** 서버가 거르고 나눈 한 쪽. 1년이 지난 이력은 서버가 지운다(docs/backend/audit/README.md) */
export async function getAuditLogs(logQuery: AuditLogQuery): Promise<AuditLogPage> {
  if (await inMock()) return searchAuditLogs(await listDemoAuditLogs(), logQuery);
  const result = await call<AuditLogResponse>(`/audit-logs?${query({
    actorId: logQuery.actorId, action: logQuery.action, from: logQuery.since, to: logQuery.until, page: logQuery.page, pageSize: AUDIT_LOG_PAGE_SIZE,
  })}`);
  const from = result.totalCount === 0 ? 0 : (result.page - 1) * result.pageSize + 1;
  return { items: result.items, total: result.totalCount, page: result.page, pages: result.totalPages, from, to: from === 0 ? 0 : from + result.items.length - 1 };
}

/** 오늘을 포함한 최근 기간을 하루씩, 오래된 날부터 (docs/backend/stats/README.md) */
export async function getUsage(range: TokenRange): Promise<UsageDay[]> {
  const days = RANGE_DAYS[range];
  return (await inMock()) ? demoUsage(days) : call<UsageDay[]>(`/usage?range=${days}`);
}

/** 같은 기간을 한 묶음으로 본 재방문·전환·면접 구성·시간대 (docs/backend/stats/README.md) */
export async function getUsageSummary(range: TokenRange): Promise<UsageSummary> {
  const days = RANGE_DAYS[range];
  return (await inMock()) ? demoUsageSummary(days) : call<UsageSummary>(`/usage/summary?range=${days}`);
}

/** 많이 나온 순서로 최대 100줄 (docs/backend/stats/README.md) */
export async function getQuestionStats(kind: StatsKind, range: TokenRange): Promise<QuestionStat[]> {
  const days = RANGE_DAYS[range];
  return (await inMock()) ? demoQuestionStats(kind, days) : call<QuestionStat[]>(`/question-stats?kind=${kind.toUpperCase()}&range=${days}`);
}
