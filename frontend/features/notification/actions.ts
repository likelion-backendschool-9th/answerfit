"use server";

import { getNotificationInbox, markNotificationRead } from "./api";

export async function getNotificationInboxAction() {
  return getNotificationInbox();
}

export async function markNotificationReadAction(id: string) {
  return markNotificationRead(id);
}
