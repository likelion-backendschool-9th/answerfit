import type { Metadata } from "next";
import { getErrorLogs } from "@/features/admin/api";
import { ERROR_LEVEL_LABEL, ERROR_SOURCE_LABEL, errorLogsHref, readErrorLogQuery } from "@/features/admin/rules";
import type { ErrorLogLevel, ErrorLogSource } from "@/features/admin/types";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "../_components/AdminPage/AdminPage";
import { Segments } from "../_components/Segments/Segments";
import { TableFooter } from "../_components/TableFooter/TableFooter";
import { ErrorLogFilters } from "./_components/ErrorLogFilters/ErrorLogFilters";
import { ErrorLogTable } from "./_components/ErrorLogTable/ErrorLogTable";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "오류 로그" };

type Props = { searchParams: Promise<Record<string, string | string[] | undefined>> };

export default async function AdminErrorLogsPage({ searchParams }: Props) {
  const query = readErrorLogQuery(await searchParams);
  await requireAdmin(errorLogsHref(query, { page: query.page }));
  const { items, ...range } = await getErrorLogs(query);
  const levels = [
    ...(["ERROR", "WARN"] as ErrorLogLevel[]).map((level) => ({ label: ERROR_LEVEL_LABEL[level], href: errorLogsHref(query, { level }), current: query.level === level })),
    { label: "전체", href: errorLogsHref(query, { level: null }), current: query.level === null },
  ];
  const sources = [
    { label: "모든 서버", href: errorLogsHref(query, { source: null }), current: query.source === null },
    ...(["BACKEND", "AI"] as ErrorLogSource[]).map((source) => ({ label: ERROR_SOURCE_LABEL[source], href: errorLogsHref(query, { source }), current: query.source === source })),
  ];
  return (
    <AdminPage title="오류 로그" description="백엔드와 AI 서버가 남긴 오류와 경고를 최근 것부터 봐요. 14일이 지나면 지워지고, 답변 원문과 예외 메시지는 남기지 않아요." today={todayInSeoul(new Date())}>
      <div className={styles.filters}>
        <Segments label="수준" items={levels} />
        <Segments label="서버" items={sources} />
        <ErrorLogFilters key={errorLogsHref(query)} query={query} />
      </div>
      {items.length > 0 ? <ErrorLogTable items={items} /> : <p className={styles.empty}>조건에 맞는 로그가 없어요.</p>}
      <TableFooter unit="건" {...range} href={(page) => errorLogsHref(query, { page })} />
    </AdminPage>
  );
}
