"use server";

import { revalidatePath } from "next/cache";
import { notFound, redirect } from "next/navigation";
import { requireAdmin, requireMember } from "@/features/session/guard";
import { ApiError } from "@/lib/backend-http";
import { noticeRequest, validNoticeId, type NoticeComment, type NoticeItem } from "./api";

type State = { error?: string };

function message(error: unknown) {
  return error instanceof ApiError ? error.message : "요청을 처리하지 못했어요. 다시 시도해 주세요.";
}

function field(form: FormData, name: string) {
  const value = form.get(name);
  return typeof value === "string" ? value : "";
}

export async function saveNotice(id: string | null, _: State, form: FormData): Promise<State> {
  if (id !== null && !validNoticeId(id)) notFound();
  await requireAdmin(id ? `/notices/${id}/edit` : "/notices/new");
  const title = field(form, "title").trim();
  const content = field(form, "content");
  if (!title || !content.trim()) return { error: "제목과 본문을 입력해 주세요." };
  let target: string;
  try {
    if (id) {
      await noticeRequest<null>(`/${id}`, { method: "PUT", body: { title, content } });
      target = id;
    } else {
      const notice = await noticeRequest<NoticeItem>("", { method: "POST", body: { title, content } });
      target = notice.id;
    }
  } catch (error) {
    return { error: message(error) };
  }
  revalidatePath("/notices");
  revalidatePath(`/notices/${target}`);
  redirect(`/notices/${target}`);
}

export async function deleteNotice(id: string): Promise<State> {
  if (!validNoticeId(id)) notFound();
  await requireAdmin(`/notices/${id}`);
  try {
    await noticeRequest<null>(`/${id}`, { method: "DELETE" });
    revalidatePath("/notices");
    revalidatePath(`/notices/${id}`);
    return {};
  } catch (error) {
    return { error: message(error) };
  }
}

export async function addNoticeComment(id: string, content: string) {
  if (!validNoticeId(id)) notFound();
  await requireMember(`/notices/${id}`);
  if (typeof content !== "string" || !content.trim()) return { error: "댓글을 입력해 주세요." };
  try {
    return { comment: await noticeRequest<NoticeComment>(`/${id}/comments`, { method: "POST", body: { content } }) };
  } catch (error) {
    return { error: message(error) };
  }
}

export async function recordNoticeView(id: string) {
  if (!validNoticeId(id)) notFound();
  await requireMember(`/notices/${id}`);
  return noticeRequest<number>(`/${id}/views`, { method: "POST" });
}
