import { questionHref } from "@/features/question/paths";

/** 화면 주소. 아직 없는 화면은 준비 중 안내로 간다 */
export const PATHS = {
  home: "/",
  login: "/login",
  signup: "/signup",
  newInterview: "/interviews/new",
  guide: "/guide",
  archive: "/archive",
  notices: "/notices",
  experiences: "/experiences",
  /** "new"는 모바일에서 새 경험을 적는 화면이다 */
  experience: (id: string) => `/experiences/${encodeURIComponent(id)}`,
  question: questionHref,
  my: "/my",
  myInterviews: "/my/interviews",
  myDocuments: "/my/documents",
  myQuestions: "/my/questions",
  myLikes: "/my/likes",
  mySettings: "/my/settings",
  admin: "/admin",
  adminQuestions: "/admin/questions",
  adminMembers: "/admin/members",
  adminAiTokens: "/admin/ai-tokens",
  adminErrorLogs: "/admin/error-logs",
  adminNotices: "/admin/notices",
  adminMessages: "/admin/messages",
  adminUsage: "/admin/usage",
  adminQuestionStats: "/admin/question-stats",
  adminAuditLogs: "/admin/audit-logs",
  adminAdmins: "/admin/admins",
  interview: (id: string) => `/interviews/${id}`,
  interviewAnalyzing: (id: string) => `/interviews/${id}/analyzing`,
  interviewResult: (id: string) => `/interviews/${id}/result`,
} as const;

/** 로그인해야 열리는 화면(requireMember). 비회원이 누르면 로그인 모달을 띄운다 */
const MEMBER_ONLY = ["/interviews", PATHS.archive, PATHS.experiences, PATHS.notices, PATHS.my];

export function isMemberOnly(pathname: string) {
  return MEMBER_ONLY.some((path) => pathname === path || pathname.startsWith(`${path}/`));
}
