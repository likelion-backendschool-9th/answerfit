import { getNotificationInbox } from "@/features/notification/api";
import { getNotificationInboxAction, markNotificationReadAction } from "@/features/notification/actions";
import { getSession } from "@/features/session/session";
import { NotificationDropdown } from "../NotificationDropdown/NotificationDropdown";

export async function Notifications() {
  const session = await getSession().catch(() => null);
  if (!session) return null;
  const inbox = await getNotificationInbox().catch(() => ({ items: [], error: "알림을 불러오지 못했어요." }));
  return <NotificationDropdown key={`${session.email}:${inbox.error ?? "available"}`} initialInbox={inbox} loadAction={getNotificationInboxAction} readAction={markNotificationReadAction} />;
}
