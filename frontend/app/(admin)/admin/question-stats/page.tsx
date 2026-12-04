import type { Metadata } from "next";
import { getQuestionStats } from "@/features/admin/api";
import type { StatsKind } from "@/features/admin/types";
import { questionStatsHref, readStatsKind, STATS_KINDS } from "@/features/admin/usage";
import { RANGES, readRange } from "@/features/aitoken/rules";
import type { TokenRange } from "@/features/aitoken/types";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "../_components/AdminPage/AdminPage";
import { Segments } from "../_components/Segments/Segments";
import { QuestionStatsTable } from "./_components/QuestionStatsTable/QuestionStatsTable";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "질문 통계" };

type Props = { searchParams: Promise<Record<string, string | string[] | undefined>> };

export default async function AdminQuestionStatsPage({ searchParams }: Props) {
  const params = await searchParams;
  const kind = readStatsKind(params);
  const range = readRange(params);
  await requireAdmin(questionStatsHref(kind, range));
  const rows = await getQuestionStats(kind, range);
  const kinds = (Object.keys(STATS_KINDS) as StatsKind[]).map((key) => ({ label: STATS_KINDS[key], href: questionStatsHref(key, range), current: key === kind }));
  const ranges = (Object.keys(RANGES) as TokenRange[]).map((key) => ({ label: RANGES[key], href: questionStatsHref(kind, key), current: key === range }));
  return (
    <AdminPage title="질문 통계" description="면접에서 많이 나온 질문과 평균 점수, 답하지 못한 비율을 봐요. 경험 면접은 질문을 매번 새로 만들어 평가 단위로 묶어요. 꼬리질문은 세지 않아요." today={todayInSeoul(new Date())}>
      <section className={styles.section} aria-label="질문 통계">
        <div className={styles.head}>
          <Segments label="면접 유형" items={kinds} />
          <Segments label="기간" items={ranges} />
        </div>
        <QuestionStatsTable kind={kind} rows={rows} />
      </section>
    </AdminPage>
  );
}
