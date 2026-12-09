import "server-only";
import { getDataMode } from "@/demo/mode";
import { listDemoNotifications, readDemoNotification } from "@/demo/notifications";
import { requireMember } from "@/features/session/guard";
import { getAccessToken } from "@/features/session/session";
import { ApiError, ApiNotConnectedError, callBackend } from "@/lib/backend-http";
import { newestFirst } from "./rules";
import type { NotificationInbox, NotificationReadResult } from "./types";

const NOT_CONNECTED = "아직 알림 서비스가 연결되지 않았어요.";
const NOTIFICATIONS_PATH = "/api/v1/notifications";

export async function getNotificationInbox(cursor?: string): Promise<NotificationInbox> {
  const session = await requireMember();
  if ((await getDataMode()) === "mock") return { items: newestFirst(await listDemoNotifications(session.email)) };
  try {
    const query = cursor === undefined ? "" : "?" + new URLSearchParams({ cursor });
    return await callBackend<NotificationInbox>(NOTIFICATIONS_PATH + query, { token: await getAccessToken() });
  } catch (error) {
    if (error instanceof ApiNotConnectedError) return { items: [], error: NOT_CONNECTED };
    return { items: [], error: "알림을 불러오지 못했어요." };
  }
}

export async function markNotificationRead(id: string): Promise<NotificationReadResult> {
  const session = await requireMember();
  if ((await getDataMode()) === "api") {
    if (typeof id !== "string" || !/^[1-9]\d{0,18}$/.test(id)) return { ok: false };
    try {
      const result = await callBackend<{ readAt: string; unreadCount: number }>(
        NOTIFICATIONS_PATH + "/" + id + "/read", { token: await getAccessToken(), method: "PATCH" },
      );
      return { ok: true, readAt: result.readAt, unreadCount: result.unreadCount };
    } catch (error) {
      if (error instanceof ApiNotConnectedError) return { ok: false, message: NOT_CONNECTED };
      if (error instanceof ApiError) return { ok: false, message: error.message };
      return { ok: false };
    }
  }
  const ok = await readDemoNotification(session.email, id);
  return ok ? { ok: true } : { ok: false, message: "알림을 찾을 수 없어요. 다시 열어 확인해 주세요." };
}
