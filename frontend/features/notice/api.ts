import "server-only";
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

export function listNotices(page: number) {
  return noticeRequest<Listing>(`?page=${page}`);
}

export function validNoticeId(id: unknown): id is string {
  return typeof id === "string" && /^[1-9]\d{0,18}$/.test(id) && BigInt(id) <= BigInt("9223372036854775807");
}

export async function getNotice(id: string) {
  if (!validNoticeId(id)) notFound();
  try {
    return await noticeRequest<NoticeDetail>(`/${id}`);
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) notFound();
    throw error;
  }
}
