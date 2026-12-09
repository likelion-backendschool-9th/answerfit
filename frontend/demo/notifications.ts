import "server-only";
import type { Notification } from "@/features/notification/types";
import { readStore, writeStore } from "./store";

/** 기존 시연 데이터로 이동한다. 실제 알림 발생·전송은 서버 구현 범위다. */
const SAMPLE: Notification[] = [
  { id: "notification-1", content: "면접 영상의 AI 분석이 완료됐어요. 결과를 확인해 보세요.", href: "/my/interviews", createdAt: "2026-11-30T01:30:00Z", readAt: null },
  { id: "notification-2", content: "내가 등록한 질문의 처리가 완료됐어요.", href: "/my/questions", createdAt: "2026-11-29T07:00:00Z", readAt: null },
  { id: "notification-3", content: "면접 영상이 3일 뒤 삭제돼요. 보관할 영상을 확인해 주세요.", href: "/my/interviews", createdAt: "2026-11-28T03:00:00Z", readAt: "2026-11-28T04:00:00Z" },
];

const key = (email: string) => `notifications:${email}`;

/** 방문자 저장소 안에서도 계정별로 분리한다. 새 시연 계정은 빈 목록이다. */
export async function listDemoNotifications(email: string): Promise<Notification[]> {
  return readStore(key(email), email === "jiwoo@answerfit.kr" ? SAMPLE : []);
}

export async function readDemoNotification(email: string, id: string): Promise<boolean> {
  const items = await listDemoNotifications(email);
  const item = items.find((item) => item.id === id);
  if (!item) return false;
  if (item.readAt) return true;
  await writeStore(key(email), items.map((item) => item.id === id ? { ...item, readAt: new Date().toISOString() } : item));
  return true;
}
