import type { Metadata } from "next";
import { PATHS } from "@/app/_lib/paths";
import { getAdmins } from "@/features/admin/api";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "../_components/AdminPage/AdminPage";
import { AdminAccounts } from "./_components/AdminAccounts/AdminAccounts";

export const metadata: Metadata = { title: "관리자 계정" };

export default async function AdminAccountsPage() {
  await requireAdmin(PATHS.adminAdmins);
  const items = await getAdmins();
  return (
    <AdminPage title="관리자 계정" description="회원을 관리자로 지정하거나 해제해요. 바뀐 권한은 그 회원의 다음 요청부터 바로 적용돼요." today={todayInSeoul(new Date())}>
      <AdminAccounts items={items} />
    </AdminPage>
  );
}
