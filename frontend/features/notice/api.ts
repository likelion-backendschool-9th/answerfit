import "server-only";
import { getDataMode } from "@/demo/mode";
import { listDemoNotices, saveDemoNotices } from "@/demo/notice";
import { getSession } from "@/features/session/session";
import { notFound } from "next/navigation";
import { getAccessToken } from "@/features/session/session";
import { ApiError, callBackend } from "@/lib/backend-http";

export type NoticeItem = { id: string; title: string; createdAt: string; views: number };
export type NoticeComment = { id: string; author: string; content: string; createdAt: string };
type NoticeDetail = { notice: NoticeItem; content: string; comments: NoticeComment[] };
type Listing = { items: NoticeItem[]; page: number; pages: number };

export async function noticeRequest<T>(path = "", options?: Parameters<typeof callBackend>[1]) {
  return callBackend<T>(`/api/v1/notices${path}`, { ...options, token: await getAccessToken() });
}

export async function listNotices(page: number): Promise<Listing> {
  if ((await getDataMode()) === "mock") {
    const notices = await listDemoNotices();
    const pages = Math.max(1, Math.ceil(notices.length / 10));
    const current = Math.min(page, pages);
    return { items: notices.slice((current - 1) * 10, current * 10).map(({ notice }) => notice), page: current, pages };
  }
  return noticeRequest<Listing>(`?page=${page}`);
}

export function validNoticeId(id: unknown): id is string {
  return typeof id === "string" && /^[1-9]\d{0,18}$/.test(id) && BigInt(id) <= BigInt("9223372036854775807");
}

export async function getNotice(id: string) {
  if (!validNoticeId(id)) notFound();
  if ((await getDataMode()) === "mock") {
    const notice = (await listDemoNotices()).find((item) => item.notice.id === id);
    if (!notice) notFound();
    return notice;
  }
  try {
    return await noticeRequest<NoticeDetail>(`/${id}`);
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) notFound();
    throw error;
  }
}

export async function createNotice(title: string, content: string) {
  if ((await getDataMode()) !== "mock") return noticeRequest<NoticeItem>("", { method: "POST", body: { title, content } });
  const notices = await listDemoNotices();
  const id = String(Math.max(0, ...notices.map((item) => Number(item.notice.id))) + 1);
  const notice = { id, title, createdAt: new Date().toISOString(), views: 0 };
  await saveDemoNotices([{ notice, content, comments: [] }, ...notices]);
  return notice;
}

export async function updateNotice(id: string, title: string, content: string) {
  if ((await getDataMode()) !== "mock") return noticeRequest<null>(`/${id}`, { method: "PUT", body: { title, content } });
  const notices = await listDemoNotices();
  const entry = notices.find((item) => item.notice.id === id);
  if (!entry) throw new ApiError(404, undefined, "공지를 찾을 수 없어요.");
  await saveDemoNotices(notices.map((item) => item.notice.id === id ? { ...item, notice: { ...item.notice, title }, content } : item));
}

export async function removeNotice(id: string) {
  if ((await getDataMode()) !== "mock") return noticeRequest<null>(`/${id}`, { method: "DELETE" });
  const notices = await listDemoNotices();
  if (!notices.some((item) => item.notice.id === id)) throw new ApiError(404, undefined, "공지를 찾을 수 없어요.");
  await saveDemoNotices(notices.filter((item) => item.notice.id !== id));
}

export async function postNoticeComment(id: string, content: string): Promise<NoticeComment> {
  if ((await getDataMode()) !== "mock") return noticeRequest<NoticeComment>(`/${id}/comments`, { method: "POST", body: { content } });
  const notices = await listDemoNotices();
  const entry = notices.find((item) => item.notice.id === id);
  if (!entry) throw new ApiError(404, undefined, "공지를 찾을 수 없어요.");
  const comment = { id: crypto.randomUUID(), author: (await getSession())?.nickname ?? "회원", content, createdAt: new Date().toISOString() };
  await saveDemoNotices(notices.map((item) => item.notice.id === id ? { ...item, comments: [...item.comments, comment] } : item));
  return comment;
}

export async function countNoticeView(id: string): Promise<number> {
  if ((await getDataMode()) !== "mock") return noticeRequest<number>(`/${id}/views`, { method: "POST" });
  const notices = await listDemoNotices();
  const entry = notices.find((item) => item.notice.id === id);
  if (!entry) throw new ApiError(404, undefined, "공지를 찾을 수 없어요.");
  const views = entry.notice.views + 1;
  await saveDemoNotices(notices.map((item) => item.notice.id === id ? { ...item, notice: { ...item.notice, views } } : item));
  return views;
}
