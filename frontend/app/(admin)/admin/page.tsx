import type { Metadata } from "next";
import { PATHS } from "@/app/_lib/paths";
import { getErrorLogs, getMemberSummary, getQuestionCounts } from "@/features/admin/api";
import { budgetFigure, type DashboardFigure } from "@/features/admin/dashboard";
import { errorLogsHref, tabHref } from "@/features/admin/rules";
import { getTokenOverview } from "@/features/aitoken/api";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "./_components/AdminPage/AdminPage";
import { DashboardCards, type DashboardCard } from "./_components/DashboardCards/DashboardCards";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "대시보드" };

const count = (value: number, note: string): DashboardFigure => ({ value: value.toLocaleString("ko-KR"), note });

/** 새 API 없이 각 화면의 조회를 모은다. 하나가 실패해도 나머지 카드는 보인다 */
export default async function AdminDashboardPage() {
  await requireAdmin(PATHS.admin);
  const today = todayInSeoul(new Date());
  const errorQuery = { level: "ERROR" as const, source: null, since: today, until: today, page: 1 };
  const [questions, errors, tokens, members] = await Promise.allSettled([
    getQuestionCounts(),
    getErrorLogs(errorQuery),
    getTokenOverview("week"),
    getMemberSummary(),
  ]);
  const of = <T,>(result: PromiseSettledResult<T>, figure: (value: T) => DashboardFigure) => (result.status === "fulfilled" ? figure(result.value) : null);

  const todo: DashboardCard[] = [
    { label: "승인 대기 질문", href: tabHref("pending"), figure: of(questions, ({ pending }) => count(pending, "회원이 올린 질문")) },
    { label: "처리 대기 신고", href: tabHref("reports"), figure: of(questions, ({ reports }) => count(reports, "신고가 들어온 질문")) },
    { label: "오늘 오류", href: errorLogsHref(errorQuery), figure: of(errors, ({ total }) => ({ ...count(total, "백엔드·AI 서버"), tone: total > 0 ? "danger" : undefined })) },
    { label: "이번 달 AI 예산", href: PATHS.adminAiTokens, figure: of(tokens, ({ providers }) => budgetFigure(providers)) },
  ];
  const usage: DashboardCard[] = [
    { label: "이번 주 가입", href: PATHS.adminMembers, figure: of(members, ({ joinedThisWeek }) => count(joinedThisWeek, "최근 7일")) },
    { label: "오늘 로그인", href: PATHS.adminMembers, figure: of(members, ({ seenToday }) => count(seenToday, "한국 시간 기준")) },
    { label: "이번 달 면접", href: PATHS.adminMembers, figure: of(members, ({ interviewsThisMonth }) => count(interviewsThisMonth, "취소한 면접 제외")) },
  ];

  return (
    <AdminPage title="대시보드" description="처리할 일과 서비스 이용 현황을 한눈에 봐요. 카드를 누르면 해당 화면으로 가요." today={today}>
      <section className={styles.section} aria-labelledby="dashboard-todo">
        <h2 id="dashboard-todo" className={styles.heading}>처리할 일</h2>
        <DashboardCards cards={todo} />
      </section>
      <section className={styles.section} aria-labelledby="dashboard-usage">
        <h2 id="dashboard-usage" className={styles.heading}>이용 현황</h2>
        <DashboardCards cards={usage} />
      </section>
    </AdminPage>
  );
}
