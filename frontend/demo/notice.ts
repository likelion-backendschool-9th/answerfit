import "server-only";
import { readStore, writeStore } from "./store";
import type { NoticeComment, NoticeItem } from "@/features/notice/api";

type Notice = { notice: NoticeItem; content: string; comments: NoticeComment[] };
const KEY = "notices";
const SEED: Notice[] = [{
  notice: { id: "1", title: "공지사항 안내", createdAt: "2026-11-01T00:00:00Z", views: 0 },
  content: "서비스 소식을 이곳에서 확인할 수 있어요.",
  comments: [],
}];

export async function listDemoNotices() {
  return readStore<Notice[]>(KEY, SEED);
}

export async function saveDemoNotices(notices: Notice[]) {
  await writeStore(KEY, notices);
}
