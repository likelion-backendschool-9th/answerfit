import "server-only";
import type { AdminMessage } from "@/features/admin/types";
import { ApiError } from "@/lib/backend-http";
import { listDemoAdmins } from "./admins";
import { DEMO_ADMIN } from "./session";
import { readStore, writeStore } from "./store";

const MESSAGES = "admin-messages";

const defaults = (): AdminMessage[] => [
  { id: "message-1", sender: DEMO_ADMIN.nickname, content: "12월 10일 새벽 2시부터 30분 동안 서비스를 점검해요.", sentAt: "2026-12-01T09:00:00Z" },
];

/** 목업은 보낸 기록만 남긴다. 회원 알림함에 넣는 일은 서버가 한다 */
export async function listDemoMessages(): Promise<AdminMessage[]> {
  return readStore(MESSAGES, defaults());
}

export async function sendDemoMessage(content: string) {
  const messages = await listDemoMessages();
  const message = { id: `message-${Date.now()}`, sender: DEMO_ADMIN.nickname, content, sentAt: new Date().toISOString() };
  await writeStore(MESSAGES, [message, ...messages].slice(0, 20));
}

/** 백엔드와 같은 규칙과 문장으로 거절한다 */
export async function sendDemoAdminMessage(id: string) {
  const target = (await listDemoAdmins()).find((admin) => admin.id === id);
  if (target?.self) throw new ApiError(400, "BACKEND-GLOBAL-101", "자기 자신에게는 보낼 수 없어요.");
  if (!target) throw new ApiError(409, "BACKEND-BUSINESS-119", "관리자가 아닌 회원이에요.");
}
