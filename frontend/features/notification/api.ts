import "server-only";
import { getDataMode } from "@/demo/mode";
import { listDemoNotifications, readDemoNotification } from "@/demo/notifications";
import { requireMember } from "@/features/session/guard";
import { newestFirst } from "./rules";
import type { NotificationInbox } from "./types";

const NOT_CONNECTED = "아직 알림 서비스가 연결되지 않았어요.";

export async function getNotificationInbox(): Promise<NotificationInbox> {
  const session = await requireMember();
  if ((await getDataMode()) !== "mock") return { items: [], error: NOT_CONNECTED };
  return { items: newestFirst(await listDemoNotifications(session.email)) };
}

export async function markNotificationRead(id: string): Promise<{ ok: boolean; message?: string }> {
  const session = await requireMember();
  if ((await getDataMode()) !== "mock") return { ok: false, message: NOT_CONNECTED };
  const ok = await readDemoNotification(session.email, id);
  return ok ? { ok: true } : { ok: false, message: "알림을 찾을 수 없어요. 다시 열어 확인해 주세요." };
}
