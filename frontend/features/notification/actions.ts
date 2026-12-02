"use server";

import { getNotificationInbox, markNotificationRead } from "./api";

export async function getNotificationInboxAction(cursor?: string) {
  return getNotificationInbox(cursor);
}

export async function markNotificationReadAction(id: string) {
  return markNotificationRead(id);
}
