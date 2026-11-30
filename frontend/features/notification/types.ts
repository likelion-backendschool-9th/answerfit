export type Notification = {
  id: string;
  content: string;
  href: string;
  createdAt: string;
  readAt: string | null;
};

export type NotificationInbox = { items: Notification[]; unreadCount?: number; nextCursor?: string | null; error?: string };
export type NotificationReadResult =
  | { ok: true; readAt?: string; unreadCount?: number }
  | { ok: false; message?: string };
