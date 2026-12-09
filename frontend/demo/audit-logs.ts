import "server-only";
import type { AuditLog } from "@/features/admin/types";
import { demoTime } from "./clock";
import { DEMO_ADMIN } from "./session";

const me = { actorId: "admin", actor: DEMO_ADMIN.nickname };
const jiho = { actorId: "jiho", actor: "지호" };

/** 시연용 관리자 이력. 목업의 조치는 여기에 쌓이지 않는다 */
const LOGS: AuditLog[] = [
  { id: "9", at: demoTime("2026-11-25", "16:02"), ...me, action: "MEMBER_LIST_VIEW", targetId: null, target: null, reason: null, detail: null },
  { id: "8", at: demoTime("2026-11-25", "15:20"), ...me, action: "AI_BUDGET_CHANGE", targetId: "anthropic", target: "Claude", reason: null, detail: "$50.00" },
  { id: "7", at: demoTime("2026-11-25", "11:42"), ...jiho, action: "REPORT_HIDE", targetId: "41", target: "본인의 가장 큰 단점은 무엇인가요?", reason: "질문 의도가 불분명해요.", detail: "신고 3건" },
  { id: "6", at: demoTime("2026-11-24", "18:05"), ...me, action: "MEMBER_SUSPEND", targetId: "minseo", target: "민서", reason: "다른 회원을 비방하는 질문을 반복해서 올렸어요.", detail: "2026-12-08 해제" },
  { id: "5", at: demoTime("2026-11-24", "10:31"), ...jiho, action: "QUESTION_APPROVE", targetId: "38", target: "프로세스와 스레드의 차이를 설명해 주세요.", reason: null, detail: null },
  { id: "4", at: demoTime("2026-11-23", "16:12"), ...jiho, action: "QUESTION_REJECT", targetId: "37", target: "아무 질문이나 해 주세요.", reason: "면접 질문으로 보기 어려워요.", detail: null },
  { id: "3", at: demoTime("2026-11-22", "09:48"), ...me, action: "NOTICE_CREATE", targetId: "3", target: "12월 정기 점검 안내", reason: null, detail: null },
  { id: "2", at: demoTime("2026-11-20", "14:00"), ...me, action: "MEMBER_INTERVIEW_LIMIT", targetId: "seoyeon", target: "서연", reason: null, detail: "무제한" },
  { id: "1", at: demoTime("2026-11-02", "13:27"), ...me, action: "ADMIN_GRANT", targetId: "jiho", target: "지호", reason: null, detail: null },
];

export const listDemoAuditLogs = async () => LOGS;
