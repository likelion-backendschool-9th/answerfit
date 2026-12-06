import type { Metadata } from "next";
import { getUsage, getUsageSummary } from "@/features/admin/api";
import { movingAverage } from "@/features/admin/dashboard";
import { RANGE_DAYS, usageHref } from "@/features/admin/usage";
import { RANGES, readRange } from "@/features/aitoken/rules";
import type { TokenRange } from "@/features/aitoken/types";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "../_components/AdminPage/AdminPage";
import { Segments } from "../_components/Segments/Segments";
import { UsageCharts } from "./_components/UsageCharts/UsageCharts";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "이용 통계" };

type Props = { searchParams: Promise<Record<string, string | string[] | undefined>> };

export default async function AdminUsagePage({ searchParams }: Props) {
  const range = readRange(await searchParams);
  await requireAdmin(usageHref(range));
  // 7일 평균을 첫날부터 채우려고 늘 90일을 읽고 고른 기간만 그린다
  const [all, summary] = await Promise.all([getUsage("quarter"), getUsageSummary(range)]);
  const shown = RANGE_DAYS[range];
  const days = all.slice(-shown);
  const averages = movingAverage(all.map((day) => day.activeMembers)).slice(-shown);
  const segments = (Object.keys(RANGES) as TokenRange[]).map((key) => ({ label: RANGES[key], href: usageHref(key), current: key === range }));
  return (
    <AdminPage title="이용 통계" description="가입·탈퇴, 활성 회원, 면접 시작과 완료를 하루씩 봐요. 날짜는 한국 시간이고, 활성 회원은 그날 서비스를 쓴 회원 수예요." today={todayInSeoul(new Date())}>
      <section className={styles.section} aria-labelledby="usage-title">
        <div className={styles.head}>
          <h2 id="usage-title" className={styles.title}>
            {RANGES[range]}
          </h2>
          <Segments label="기간" items={segments} />
        </div>
        <UsageCharts title={RANGES[range]} days={days} averages={averages} summary={summary} />
      </section>
    </AdminPage>
  );
}
