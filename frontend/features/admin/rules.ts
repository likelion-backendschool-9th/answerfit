import { addDays, daysUntil, startedLabel } from "@/features/interview/result";
import { CS_CATEGORIES, REPORT_REASONS, TEXT_MAX, TEXT_MIN } from "@/features/question/rules";
import type { QuestionKind } from "@/features/question/types";
import type { AdminCategories, AdminMember, AuditAction, AuditLog, BankPage, BankQuestion, ErrorLog, ErrorLogLevel, ErrorLogSource, LoginProvider, QuestionDraft, ReportedQuestion, ReportEntry } from "./types";

type Params = Record<string, string | string[] | undefined>;
const one = (params: Params, name: string) => (typeof params[name] === "string" ? params[name] : "");
const pageOf = (params: Params) => {
  const page = Number(one(params, "page"));
  return Number.isInteger(page) && page > 0 ? page : 1;
};
const href = (path: string, values: Record<string, string | number | null | undefined>) => {
  const params = new URLSearchParams();
  for (const [name, value] of Object.entries(values)) if (value) params.set(name, String(value));
  const text = params.toString();
  return text ? `${path}?${text}` : path;
};

function paginate<T>(items: T[], page: number, size: number) {
  const pages = Math.max(1, Math.ceil(items.length / size));
  const current = Math.min(page, pages);
  const start = (current - 1) * size;
  const shown = items.slice(start, start + size);
  return { items: shown, total: items.length, page: current, pages, from: shown.length === 0 ? 0 : start + 1, to: start + shown.length };
}

// ---------- 문제 은행 ----------
export const PERSONALITY_CATEGORIES = ["협업", "성장", "지원 동기", "문제 해결"];
export const BANK_PAGE_SIZE = 10;
/** 승인 대기·신고 목록은 쪽을 나누지 않고 최근 것부터 이만큼만 받는다 */
export const LIST_LIMIT = 100;
/** 받은 것보다 전체가 많으면 일부만 보인다고 알린다. 다 받았으면 null */
export const partialListNotice = (shown: number, total: number) => (total > shown ? `전체 ${total}건 중 최근 ${shown}건만 보여요.` : null);
export const ANSWER_MAX = 2000;
export const HINT_MAX = 2000;
export const KEYWORD_MAX = 20;
export const KEYWORD_COUNT = 10;
export const SEARCH_MAX = 100;
export const KIND_NAME = { cs: "CS", personality: "인성" } as const;
/** 목업의 분류. ID와 이름이 같다 */
export const MOCK_CATEGORIES: AdminCategories = {
  cs: CS_CATEGORIES.map((name) => ({ id: name, name })),
  personality: PERSONALITY_CATEGORIES.map((name) => ({ id: name, name })),
};

export const TABS = ["bank", "pending", "reports"] as const;
export type Tab = (typeof TABS)[number];
export const readTab = (params: Params): Tab => TABS.find((tab) => tab === one(params, "tab")) ?? "bank";

export const tabHref = (tab: Tab) => href("/admin/questions", { tab: tab === "bank" ? null : tab });

/** category는 분류 ID다 */
export type BankQuery = { kind: QuestionKind | null; category: string | null; keyword: string; page: number };

/** 검색어는 코드 포인트로 100자까지만 받는다(UTF-16으로 자르면 이모지가 깨진다) */
export function readBankQuery(params: Params): BankQuery {
  const kind = one(params, "kind");
  return { kind: kind === "cs" || kind === "personality" ? kind : null, category: one(params, "category") || null, keyword: [...one(params, "q").trim()].slice(0, SEARCH_MAX).join(""), page: pageOf(params) };
}

export function bankHref(query: BankQuery, change: Partial<BankQuery> = {}) {
  const next = { ...query, page: 1, ...change };
  return href("/admin/questions", { kind: next.kind, category: next.category, q: next.keyword, page: next.page > 1 ? next.page : null });
}

/** 목업에서만 쓴다. 실제 API는 서버가 거르고 나눈다. 질문 내용이나 코드로 찾는다 */
export function searchBank(questions: BankQuestion[], query: BankQuery): BankPage {
  const keyword = query.keyword.toLowerCase();
  const found = questions.filter(
    ({ kind, categoryId, text, code }) =>
      (!query.kind || kind === query.kind) && (!query.category || categoryId === query.category) && (text.toLowerCase().includes(keyword) || code.toLowerCase().includes(keyword)),
  );
  return paginate(found, query.page, BANK_PAGE_SIZE);
}

export type DraftErrors = Partial<Record<"category" | "text" | "answer" | "hint" | "keywords", string>>;
const length = (text: string) => [...text].length;

/** CS는 분류가 꼭 있어야 하고, 인성은 비워도 된다(docs/backend/question/admin-question-contracts.md) */
export function draftErrors({ kind, categoryId, text, answer, hint, keywords }: QuestionDraft, categories: AdminCategories): DraftErrors {
  const errors: DraftErrors = {};
  const known = categories[kind].some(({ id }) => id === categoryId);
  if (kind === "cs" ? !known : categoryId !== "" && !known) errors.category = "카테고리를 골라 주세요.";
  if (length(text) < TEXT_MIN || length(text) > TEXT_MAX) errors.text = `질문은 ${TEXT_MIN}~${TEXT_MAX}자로 써 주세요.`;
  if (length(answer) < 1 || length(answer) > ANSWER_MAX) errors.answer = `모범답안은 1~${ANSWER_MAX.toLocaleString("ko-KR")}자로 써 주세요.`;
  if (length(hint) > HINT_MAX) errors.hint = `힌트는 ${HINT_MAX.toLocaleString("ko-KR")}자까지 쓸 수 있어요.`;
  if (keywords.length > KEYWORD_COUNT || keywords.some((keyword) => length(keyword) < 1 || length(keyword) > KEYWORD_MAX)) errors.keywords = `키워드는 ${KEYWORD_COUNT}개까지, 하나에 ${KEYWORD_MAX}자까지 쓸 수 있어요.`;
  return errors;
}

/** 빈 값과 중복을 뺀다. 답안은 Markdown 원문이라 앞뒤 공백만 지우고, 힌트는 비어 있을 때만 지운다 */
export const cleanDraft = (draft: QuestionDraft): QuestionDraft => ({
  ...draft,
  text: draft.text.trim(),
  answer: draft.answer.trim(),
  hint: draft.hint.trim() ? draft.hint : "",
  keywords: [...new Set(draft.keywords.map((keyword) => keyword.trim()).filter(Boolean))],
});

/** 바뀐 칸만 고른다. 바뀌지 않은 답안·키워드를 보내면 진행 중인 AI 생성이 취소될 수 있다 */
export function changedFields(before: BankQuestion, draft: QuestionDraft) {
  const changed: Partial<Record<"categoryId" | "content" | "modelAnswer" | "hint" | "keywords", unknown>> = {};
  if ((before.categoryId ?? "") !== draft.categoryId) changed.categoryId = draft.categoryId || null;
  if (before.text !== draft.text) changed.content = draft.text;
  if (before.answer !== draft.answer) changed.modelAnswer = draft.answer;
  if (before.hint !== draft.hint) changed.hint = draft.hint || null;
  if (before.keywords.join("\n") !== draft.keywords.join("\n")) changed.keywords = draft.keywords;
  return changed;
}

// ---------- 신고 ----------
/** 패널을 닫은 상태 */
const CLOSED = "none";
export const reportHref = (id: string | null) => href("/admin/questions", { tab: "reports", report: id ?? CLOSED });

/** 고르지 않았으면 처리할 것 가운데 첫 번째를 보여 준다 */
export function pickReport(reports: ReportedQuestion[], selected: string | string[] | undefined) {
  if (selected === CLOSED) return null;
  return reports.find(({ id }) => id === selected) ?? reports.find(({ status }) => status === "waiting") ?? reports[0] ?? null;
}

const SHORT_REASON: Record<string, string> = { "질문 내용이 사실과 달라요": "사실과 다름", "모범답안이 틀렸어요": "모범답안 오류", "이미 있는 질문과 중복돼요": "중복", "부적절한 표현이 있어요": "부적절한 표현", 기타: "기타" };
export const shortReason = (reason: string) => SHORT_REASON[reason] ?? reason;

const REASON_CODES = ["WRONG_QUESTION", "WRONG_ANSWER", "DUPLICATE", "INAPPROPRIATE", "ETC"];
/** 백엔드 사유 코드를 화면 문장으로. 모르는 코드는 그대로 */
export const reasonLabel = (code: string) => REPORT_REASONS[REASON_CODES.indexOf(code)] ?? code;

/** 사유별 건수(코드 → 건수)를 많은 것부터. 0건은 뺀다 */
export const sortReasons = (counts: Record<string, number>) =>
  REPORT_REASONS.map((reason, i) => ({ reason, count: counts[REASON_CODES[i]] ?? counts[reason] ?? 0 }))
    .filter(({ count }) => count > 0)
    .sort((a, b) => b.count - a.count);

/** 목업에서 신고 목록으로 사유별 건수를 센다 */
export const countReasons = (entries: Pick<ReportEntry, "reason">[]) =>
  sortReasons(Object.fromEntries(REPORT_REASONS.map((reason) => [reason, entries.filter((entry) => entry.reason === reason).length])));

/** 신고 조치·반려 사유. 1~300자 */
export function moderationReasonError(reason: string) {
  const size = length(reason.trim());
  if (size < 1) return "사유를 써 주세요.";
  if (size > REASON_MAX) return `사유는 ${REASON_MAX}자까지 쓸 수 있어요.`;
}

// ---------- 회원 ----------
export const MEMBER_PAGE_SIZE = 8;
export const PROVIDER_LABEL: Record<LoginProvider, string> = { local: "로컬", github: "GitHub", kakao: "카카오", google: "구글" };
export const MEMBER_SORTS = { joined: "최근 가입순", seen: "최근 접속순", interviews: "면접 많은 순" } as const;
export type MemberSort = keyof typeof MEMBER_SORTS;
export type MemberStatus = "active" | "suspended";
export type MemberQuery = { status: MemberStatus | null; provider: LoginProvider | null; keyword: string; sort: MemberSort; page: number };

export function readMemberQuery(params: Params): MemberQuery {
  const status = one(params, "status");
  const provider = one(params, "provider");
  const sort = one(params, "sort");
  return {
    status: status === "active" || status === "suspended" ? status : null,
    provider: Object.hasOwn(PROVIDER_LABEL, provider) ? (provider as LoginProvider) : null,
    keyword: one(params, "q").trim().slice(0, 100),
    sort: sort === "seen" || sort === "interviews" ? sort : "joined",
    page: pageOf(params),
  };
}

export function membersHref(query: MemberQuery, change: Partial<MemberQuery> = {}) {
  const next = { ...query, page: 1, ...change };
  return href("/admin/members", { status: next.status, provider: next.provider, q: next.keyword, sort: next.sort === "joined" ? null : next.sort, page: next.page > 1 ? next.page : null });
}

const MEMBER_ORDER: Record<MemberSort, (a: AdminMember, b: AdminMember) => number> = {
  joined: (a, b) => b.joinedOn.localeCompare(a.joinedOn),
  seen: (a, b) => b.lastSeenOn.localeCompare(a.lastSeenOn),
  interviews: (a, b) => b.interviews - a.interviews,
};

export function searchMembers(members: AdminMember[], query: MemberQuery) {
  const keyword = query.keyword.toLowerCase();
  const found = members
    .filter(
      ({ suspension, provider, email, nickname }) =>
        (!query.status || (query.status === "suspended") === (suspension !== null)) && (!query.provider || provider === query.provider) && (email.toLowerCase().includes(keyword) || nickname.toLowerCase().includes(keyword)),
    )
    .sort(MEMBER_ORDER[query.sort]);
  return paginate(found, query.page, MEMBER_PAGE_SIZE);
}

export const PERIODS = { week: { label: "7일", days: 7 }, month: { label: "30일", days: 30 }, forever: { label: "영구", days: null } } as const;
export type SuspendPeriod = keyof typeof PERIODS;
export const REASON_MAX = 300;

/** 계정당 면접 한도로 정할 수 있는 범위. 백엔드와 같다 (docs/backend/user/interview-limit.md) */
export const INTERVIEW_LIMIT_MIN = 0;
export const INTERVIEW_LIMIT_MAX = 100;

/** 회원별 한도 설정. null은 기본값, "unlimited"는 무제한 */
export type LimitSetting = number | null | "unlimited";

/** 비우면 기본값(null). 정수가 아니거나 범위 밖이면 오류 문장 */
export function readInterviewLimit(raw: string): { value: number | null } | { error: string } {
  const text = raw.trim();
  if (text === "") return { value: null };
  if (!/^\d+$/.test(text)) return { error: "숫자로 써 주세요." };
  const value = Number(text);
  if (value < INTERVIEW_LIMIT_MIN || value > INTERVIEW_LIMIT_MAX) return { error: `면접 한도는 ${INTERVIEW_LIMIT_MIN}~${INTERVIEW_LIMIT_MAX}회로 정해 주세요.` };
  return { value };
}

/** 풀리는 날. 그날 0시에 풀린다. 영구면 null */
export function releaseOn(period: SuspendPeriod, today: string) {
  const { days } = PERIODS[period];
  return days === null ? null : addDays(today, days);
}

export function suspendError(period: string, reason: string) {
  if (!Object.hasOwn(PERIODS, period)) return "정지 기간을 골라 주세요.";
  if (length(reason) < 1 || length(reason) > REASON_MAX) return `정지 사유를 1~${REASON_MAX}자로 써 주세요.`;
}

/** 풀리는 날이 되면 정지가 아니다 */
export const isSuspended = (release: string | null, today: string) => release === null || daysUntil(release, today) > 0;

/** 2026-12-02에 풀리면 12.01까지 */
export const suspendedLabel = (release: string | null) => (release ? `정지 · ${addDays(release, -1).slice(5).replace("-", ".")}까지` : "정지 · 영구");

/** 11.24 23:52 */
export const shortTime = (at: string) => startedLabel(at).replace(/^\d{4}\.(\d\d\.\d\d) \(.\) /, "$1 ");

/** 2026.12.02 (수) */
export const dayLabel = (date: string) => startedLabel(`${date}T00:00:00+09:00`).replace(/ \d\d:\d\d$/, "");

export function seenLabel(date: string, today: string) {
  const days = daysUntil(today, date);
  if (days <= 0) return "오늘";
  return days === 1 ? "어제" : date.slice(5).replace("-", ".");
}

/** 오류 로그 한 쪽의 줄 수 */
export const ERROR_LOG_PAGE_SIZE = 50;
export const ERROR_LEVEL_LABEL: Record<ErrorLogLevel, string> = { ERROR: "오류", WARN: "경고" };
export const ERROR_SOURCE_LABEL: Record<ErrorLogSource, string> = { BACKEND: "백엔드", AI: "AI 서버" };

/** level이 null이면 경고와 오류를 모두 본다. since·until은 서울 날짜(yyyy-MM-dd)이고 비우면 기간 제한이 없다 */
export type ErrorLogQuery = { level: ErrorLogLevel | null; source: ErrorLogSource | null; since: string; until: string; page: number };

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** 기본은 오류만 본다. 경고까지 보려면 고른다 */
export function readErrorLogQuery(params: Params): ErrorLogQuery {
  const level = one(params, "level");
  const source = one(params, "source");
  const since = one(params, "since");
  const until = one(params, "until");
  return {
    level: level === "all" ? null : level === "warn" ? "WARN" : "ERROR",
    source: source === "backend" ? "BACKEND" : source === "ai" ? "AI" : null,
    since: DATE.test(since) ? since : "",
    until: DATE.test(until) ? until : "",
    page: pageOf(params),
  };
}

export function errorLogsHref(query: ErrorLogQuery, change: Partial<ErrorLogQuery> = {}) {
  const next = { ...query, page: 1, ...change };
  return href("/admin/error-logs", {
    level: next.level === null ? "all" : next.level === "WARN" ? "warn" : null,
    source: next.source?.toLowerCase(),
    since: next.since,
    until: next.until,
    page: next.page > 1 ? next.page : null,
  });
}

const SEOUL_TIME = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit", hourCycle: "h23" });

/** 서울 시각 "2026-12-03 16:40:18" */
export const errorLogTime = (iso: string) => SEOUL_TIME.format(new Date(iso)).replace(", ", " ");

/** 목업 로그를 서버와 같은 규칙으로 거르고 나눈다 */
export function searchErrorLogs(logs: ErrorLog[], query: ErrorLogQuery) {
  const day = (iso: string) => errorLogTime(iso).slice(0, 10);
  const found = logs
    .filter((log) => (query.level === null || log.level === query.level) && (query.source === null || log.source === query.source))
    .filter((log) => (!query.since || day(log.at) >= query.since) && (!query.until || day(log.at) <= query.until))
    .sort((a, b) => b.at.localeCompare(a.at));
  return paginate(found, query.page, ERROR_LOG_PAGE_SIZE);
}

// ---------- 관리자 이력 ----------
export const AUDIT_LOG_PAGE_SIZE = 50;
export const AUDIT_ACTION_LABEL: Record<AuditAction, string> = {
  ADMIN_GRANT: "관리자 지정", ADMIN_REVOKE: "관리자 해제",
  MEMBER_SUSPEND: "회원 정지", MEMBER_RELEASE: "정지 해제", MEMBER_INTERVIEW_LIMIT: "면접 한도 변경",
  QUESTION_CREATE: "질문 등록", QUESTION_UPDATE: "질문 수정", QUESTION_DELETE: "질문 삭제", QUESTION_RESTORE: "질문 복구", QUESTION_RUBRIC_UNIT: "평가 단위 변경",
  QUESTION_APPROVE: "질문 승인", QUESTION_REJECT: "질문 반려", QUESTION_REGENERATE: "모범 답안 재생성",
  REPORT_HIDE: "신고 질문 숨김", REPORT_DELETE: "신고 질문 삭제", REPORT_DISMISS: "신고 기각",
  AI_PROVIDER_CHANGE: "AI 모델 변경", AI_BUDGET_CHANGE: "AI 예산 변경",
  NOTICE_CREATE: "공지 등록", NOTICE_UPDATE: "공지 수정", NOTICE_DELETE: "공지 삭제",
  MESSAGE_SEND_ALL: "전체 메시지 발송", MESSAGE_SEND_ADMIN: "관리자 메시지 발송",
  MEMBER_LIST_VIEW: "회원 목록 열람", ADMIN_LIST_VIEW: "관리자 목록 열람", QUESTION_LIST_VIEW: "질문 목록 열람", REPORT_LIST_VIEW: "신고 목록 열람",
};

/** actorId·action이 null이면 모두 본다. since·until은 서울 날짜(yyyy-MM-dd)이고 비우면 기간 제한이 없다 */
/** 알림 한 줄에 들어가는 길이. 서버와 같다(docs/backend/notification/admin-message.md) */
export const MESSAGE_MAX = 200;

export function messageError(content: string): string | undefined {
  const text = content.trim();
  if (!text || text.length > MESSAGE_MAX || /[\r\n]/.test(text)) return `메시지는 줄바꿈 없이 1~${MESSAGE_MAX}자로 써 주세요.`;
}

export type AuditLogQuery = { actorId: string | null; action: AuditAction | null; since: string; until: string; page: number };

export function readAuditLogQuery(params: Params): AuditLogQuery {
  const action = one(params, "action");
  const since = one(params, "since");
  const until = one(params, "until");
  return {
    actorId: one(params, "actor") || null,
    action: Object.hasOwn(AUDIT_ACTION_LABEL, action) ? (action as AuditAction) : null,
    since: DATE.test(since) ? since : "",
    until: DATE.test(until) ? until : "",
    page: pageOf(params),
  };
}

export function auditLogsHref(query: AuditLogQuery, change: Partial<AuditLogQuery> = {}) {
  const next = { ...query, page: 1, ...change };
  return href("/admin/audit-logs", { actor: next.actorId, action: next.action, since: next.since, until: next.until, page: next.page > 1 ? next.page : null });
}

/** 목업 이력을 서버와 같은 규칙으로 거르고 나눈다 */
export function searchAuditLogs(logs: AuditLog[], query: AuditLogQuery) {
  const day = (iso: string) => errorLogTime(iso).slice(0, 10);
  const found = logs
    .filter((log) => (query.actorId === null || log.actorId === query.actorId) && (query.action === null || log.action === query.action))
    .filter((log) => (!query.since || day(log.at) >= query.since) && (!query.until || day(log.at) <= query.until))
    .sort((a, b) => b.at.localeCompare(a.at));
  return paginate(found, query.page, AUDIT_LOG_PAGE_SIZE);
}
