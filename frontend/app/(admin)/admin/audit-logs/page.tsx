import type { Metadata } from "next";
import { getAdmins, getAuditLogs } from "@/features/admin/api";
import { auditLogsHref, readAuditLogQuery } from "@/features/admin/rules";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "../_components/AdminPage/AdminPage";
import { TableFooter } from "../_components/TableFooter/TableFooter";
import { AuditLogFilters } from "./_components/AuditLogFilters/AuditLogFilters";
import { AuditLogTable } from "./_components/AuditLogTable/AuditLogTable";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "관리자 이력" };

type Props = { searchParams: Promise<Record<string, string | string[] | undefined>> };

export default async function AdminAuditLogsPage({ searchParams }: Props) {
  const query = readAuditLogQuery(await searchParams);
  await requireAdmin(auditLogsHref(query, { page: query.page }));
  const [{ items, ...range }, admins] = await Promise.all([getAuditLogs(query), getAdmins()]);
  // 해제된 관리자는 목록에 없으니 주소로 고른 사람도 이름을 보인다
  const actors = Object.fromEntries(admins.map((admin) => [admin.id, admin.nickname]));
  if (query.actorId && !actors[query.actorId]) actors[query.actorId] = items[0]?.actor ?? "해제된 관리자";
  return (
    <AdminPage title="관리자 이력" description="관리자가 회원·질문·공지·AI 설정을 바꾼 기록을 최근 것부터 봐요. 1년이 지난 기록은 지워져요." today={todayInSeoul(new Date())}>
      <div className={styles.filters}>
        <AuditLogFilters key={auditLogsHref(query)} query={query} actors={actors} />
      </div>
      {items.length > 0 ? <AuditLogTable items={items} /> : <p className={styles.empty}>조건에 맞는 기록이 없어요.</p>}
      <TableFooter unit="건" {...range} href={(page) => auditLogsHref(query, { page })} />
    </AdminPage>
  );
}
