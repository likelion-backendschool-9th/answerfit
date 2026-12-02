import type { Metadata } from "next";
import { getTokenOverview } from "@/features/aitoken/api";
import { RANGES, rangeHref, readRange } from "@/features/aitoken/rules";
import type { TokenRange } from "@/features/aitoken/types";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "../_components/AdminPage/AdminPage";
import { Segments } from "../_components/Segments/Segments";
import { ProviderTable } from "./_components/ProviderTable/ProviderTable";
import { UsageReport } from "./_components/UsageReport/UsageReport";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "AI 토큰 관리" };

type Props = { searchParams: Promise<Record<string, string | string[] | undefined>> };

export default async function AdminAiTokensPage({ searchParams }: Props) {
  const range = readRange(await searchParams);
  await requireAdmin(rangeHref(range));
  const { providers, usage } = await getTokenOverview(range);
  const segments = (Object.keys(RANGES) as TokenRange[]).map((key) => ({ label: RANGES[key], href: rangeHref(key), current: key === range }));
  return (
    <AdminPage title="AI 토큰 관리" description="전체 기능에 쓸 AI 모델을 고르고, 이번 달 남은 예산과 모델별 요청당 사용량을 봐요. 비용은 제공자 집계라 몇 시간 늦을 수 있어요." today={todayInSeoul(new Date())}>
      <section className={styles.section} aria-labelledby="providers-title">
        <h2 id="providers-title" className={styles.title}>
          AI 모델
        </h2>
        <ProviderTable providers={providers} />
      </section>
      <section className={styles.section} aria-labelledby="usage-title">
        <div className={styles.head}>
          <h2 id="usage-title" className={styles.title}>
            사용량
          </h2>
          <Segments label="기간" items={segments} />
        </div>
        <div className={styles.usage}>
          <UsageReport usage={usage} />
        </div>
      </section>
    </AdminPage>
  );
}
