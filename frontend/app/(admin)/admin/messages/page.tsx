import type { Metadata } from "next";
import { PATHS } from "@/app/_lib/paths";
import { getMessages } from "@/features/admin/api";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "../_components/AdminPage/AdminPage";
import { MessageBoard } from "./_components/MessageBoard/MessageBoard";

export const metadata: Metadata = { title: "메시지 보내기" };

export default async function AdminMessagesPage() {
  await requireAdmin(PATHS.adminMessages);
  const items = await getMessages();
  return (
    <AdminPage title="메시지 보내기" description="모든 회원의 알림함에 한 줄 메시지를 보내요. 보낸 메시지는 고치거나 지울 수 없어요." today={todayInSeoul(new Date())}>
      <MessageBoard items={items} />
    </AdminPage>
  );
}
