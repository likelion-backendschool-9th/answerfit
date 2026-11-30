import type { Notification } from "./types";

/** 외부 주소나 실행 가능한 URL은 알림 이동 대상으로 쓰지 않는다. */
export function notificationHref(href: string): string {
  if (!href.startsWith("/") || href.startsWith("//") || /[\\\u0000-\u0020]/.test(href)) return "/my";
  return href;
}

export function newestFirst(items: Notification[]): Notification[] {
  return [...items].sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt));
}

export function notificationTime(value: string): string {
  return new Intl.DateTimeFormat("ko-KR", {
    timeZone: "Asia/Seoul", month: "long", day: "numeric", hour: "2-digit", minute: "2-digit", hour12: false,
  }).format(new Date(value));
}
