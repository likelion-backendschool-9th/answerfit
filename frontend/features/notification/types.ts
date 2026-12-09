export type Notification = {
  id: string;
  content: string;
  /** 누르면 이동할 곳. 관리자 메시지처럼 한 줄 글뿐이면 null이다 */
  href: string | null;
  createdAt: string;
  readAt: string | null;
};

export type NotificationInbox = { items: Notification[]; unreadCount?: number; nextCursor?: string | null; error?: string };
export type NotificationReadResult =
  | { ok: true; readAt?: string; unreadCount?: number }
  | { ok: false; message?: string };
