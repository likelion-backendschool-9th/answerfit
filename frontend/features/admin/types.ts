import type { QuestionKind } from "@/features/question/types";

/**
 * 화면이 쓰는 관리자 문제은행 값. 백엔드 응답(docs/backend/question/admin-question-contracts.md)을 api.ts가 바꿔 넣는다.
 * ID와 revision은 문자열이다
 */
/** ready: 답안 있음, generating: AI 생성 중, failed: AI 생성 실패, none: 답안 상태 없음(관리자 직접 입력 등) */
export type AnswerState = "ready" | "generating" | "failed" | "none";

export type BankQuestion = {
  id: string;
  code: string;
  /** 수정할 때 expectedRevision으로 보낸다 */
  revision: string;
  kind: QuestionKind;
  /** 인성 질문은 분류가 없을 수 있다 */
  categoryId: string | null;
  /** 보여 줄 분류 이름. 분류가 없으면 대분류 이름 */
  category: string;
  text: string;
  answerState: AnswerState;
  /** 신고로 숨겼다 */
  hidden: boolean;
  /** 올린 사용자의 닉네임. 관리자가 등록했으면 null */
  source: string | null;
  likes: number;
  /** YYYY-MM-DD */
  updatedOn: string;
  answer: string;
  hint: string;
  keywords: string[];
  canRestore: boolean;
  canRegenerate: boolean;
};

export type QuestionDraft = { kind: QuestionKind; categoryId: string; text: string; answer: string; hint: string; keywords: string[] };

export type CategoryOption = { id: string; name: string };
export type AdminCategories = Record<QuestionKind, CategoryOption[]>;

export type PageRange = { total: number; page: number; pages: number; from: number; to: number };
/** interpretedKeyword: 서버가 검색어를 사전의 이 말로 넓혀 찾았다 */
export type BankPage = PageRange & { items: BankQuestion[]; interpretedKeyword?: string | null };
/** 탭과 분류 버튼의 건수. 필터 전 전체 건수다 */
export type QuestionCounts = { bank: number; cs: number; personality: number; pending: number; reports: number };

export type PendingQuestion = {
  id: string;
  code: string;
  revision: string;
  category: string;
  text: string;
  nickname: string;
  email: string;
  /** ISO */
  createdAt: string;
  similar: { id: string; code: string; text: string } | null;
};

/** waiting: 처리할 신고 있음, hidden: 질문 숨김, closed: 처리 끝, deleted: 질문 삭제됨 */
export type ReportStatus = "waiting" | "hidden" | "closed" | "deleted";
export type ReportEntry = { id: string; reason: string; detail: string; /** ISO */ at: string; pending: boolean };
export type ReportedQuestion = {
  /** 질문 ID */
  id: string;
  code: string;
  text: string;
  status: ReportStatus;
  pendingCount: number;
  reportCount: number;
  /** ISO */
  latestAt: string;
  /** 전체 신고 이력의 사유별 건수. 많은 것부터 */
  reasons: { reason: string; count: number }[];
  /** 고른 질문만 채운다. 최근 것부터 */
  entries: ReportEntry[];
};
/** HIDE: 질문 숨김, DISMISS: 문제 없음, DELETE: 질문 삭제. 셋 다 고른 신고를 끝내고 사유를 남긴다 */
export type ReportAction = "HIDE" | "DISMISS" | "DELETE";

export type LoginProvider = "local" | "github" | "kakao" | "google";
export type Suspension = { /** 풀리는 날(YYYY-MM-DD). 영구면 null */ releaseOn: string | null; reason: string };
export type AdminMember = {
  id: string;
  nickname: string;
  email: string;
  provider: LoginProvider;
  /** YYYY-MM-DD */
  joinedOn: string;
  lastSeenOn: string;
  interviews: number;
  questions: number;
  suspension: Suspension | null;
  /** 실제로 적용되는 계정당 면접 한도. null이면 무제한 */
  interviewLimit: number | null;
  /** 관리자가 따로 정한 한도(무제한 포함)면 true, 기본값이면 false */
  customInterviewLimit: boolean;
};
export type MemberSummary = { joinedThisWeek: number; seenToday: number; interviewsThisMonth: number; releasedThisWeek: number };

/** 지정 기록이 없으면(SQL로 지정한 첫 관리자 등) grantedOn·grantedBy가 null이다. self는 로그인한 관리자 자신인지다 */
/** 회원 전체에게 보낸 한 줄 메시지. sentAt은 ISO 시각 */
export type AdminMessage = { id: string; sender: string | null; content: string; sentAt: string };

export type AdminAccount = { id: string; nickname: string; email: string; /** YYYY-MM-DD */ grantedOn: string | null; grantedBy: string | null; self: boolean };

export type ActionResult = { error?: string };

/** 오류 로그. 서버가 경고(WARN) 이상만 모은다 */
export type ErrorLogLevel = "ERROR" | "WARN";
export type ErrorLogSource = "BACKEND" | "AI";
/** exception은 예외 종류와 호출 위치다. 원문이 섞일 수 있어 예외 메시지는 서버가 남기지 않는다 */
export type ErrorLog = { id: string; at: string; source: ErrorLogSource; level: ErrorLogLevel; logger: string; message: string; exception: string | null };
export type ErrorLogPage = PageRange & { items: ErrorLog[] };

/** 관리자 이력. 화면의 이름은 AUDIT_ACTION_LABEL이 정한다(docs/backend/audit/README.md) */
export type AuditAction =
  | "ADMIN_GRANT" | "ADMIN_REVOKE"
  | "MEMBER_SUSPEND" | "MEMBER_RELEASE" | "MEMBER_INTERVIEW_LIMIT"
  | "QUESTION_CREATE" | "QUESTION_UPDATE" | "QUESTION_DELETE" | "QUESTION_RESTORE" | "QUESTION_RUBRIC_UNIT"
  | "QUESTION_APPROVE" | "QUESTION_REJECT" | "QUESTION_REGENERATE"
  | "REPORT_HIDE" | "REPORT_DELETE" | "REPORT_DISMISS"
  | "AI_PROVIDER_CHANGE" | "AI_BUDGET_CHANGE"
  | "NOTICE_CREATE" | "NOTICE_UPDATE" | "NOTICE_DELETE"
  | "MESSAGE_SEND_ALL" | "MESSAGE_SEND_ADMIN"
  | "MEMBER_LIST_VIEW" | "ADMIN_LIST_VIEW" | "QUESTION_LIST_VIEW" | "REPORT_LIST_VIEW";
/** actor는 탈퇴한 관리자면 null이다. target은 조치할 때의 이름이나 내용 앞부분이다 */
export type AuditLog = { id: string; at: string; actorId: string; actor: string | null; action: AuditAction; targetId: string | null; target: string | null; reason: string | null; detail: string | null };
export type AuditLogPage = PageRange & { items: AuditLog[] };

/** 이용 통계 하루. date는 한국 날짜(YYYY-MM-DD)다. interviewsCompleted는 그날 시작한 면접 중 완료된 수다 */
export type UsageDay = { date: string; signups: number; withdrawals: number; activeMembers: number; interviewsStarted: number; interviewsCompleted: number };
/**
 * 기간 한 묶음의 분석. activeMembers는 하루라도 활성인 회원, returningMembers는 그중 이틀 이상, interviewers는 그중 면접을 시작한 회원.
 * companyTypes·statuses는 회차 수, interviewTypes는 섹션 수(한 회차에 여럿), startsByWeekdayHour는 한국 시간 [월=0..일=6][0..23시] 면접 시작 수
 */
export type UsageSummary = {
  activeMembers: number;
  returningMembers: number;
  interviewers: number;
  companyTypes: Partial<Record<"PRIVATE" | "PUBLIC", number>>;
  interviewTypes: Partial<Record<"EXPERIENCE" | "CS" | "PERSONALITY" | "PT", number>>;
  statuses: Partial<Record<"IN_PROGRESS" | "ANALYZING" | "ANALYSIS_FAILED" | "COMPLETED", number>>;
  startsByWeekdayHour: number[][];
};

/** 질문 통계 한 줄. key는 CS·인성이면 문제은행 질문 ID, 경험이면 평가 단위 ID다. code·content는 경험이면 null이다 */
export type QuestionStat = { key: string; code: string | null; content: string | null; asked: number; answered: number; evasive: number; scored: number; averageScore: number | null };
export type StatsKind = "cs" | "personality" | "experience";
