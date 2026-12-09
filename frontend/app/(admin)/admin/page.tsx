import type { Metadata } from "next";
import { PATHS } from "@/app/_lib/paths";
import { Icon } from "@/components/ui/Icon/Icon";
import { getAuditLogs, getErrorLogs, getMemberSummary, getQuestionCounts, getUsage } from "@/features/admin/api";
import { budgetFigure, movingAverage } from "@/features/admin/dashboard";
import { AUDIT_ACTION_LABEL, ERROR_SOURCE_LABEL, errorLogsHref, errorLogTime, tabHref } from "@/features/admin/rules";
import { completionRate } from "@/features/admin/usage";
import { getTokenOverview } from "@/features/aitoken/api";
import { formatCount } from "@/features/aitoken/rules";
import { todayInSeoul } from "@/features/interview/setup";
import { requireAdmin } from "@/features/session/guard";
import { cn } from "@/lib/cn";
import { AdminPage } from "./_components/AdminPage/AdminPage";
import { DashboardPanel, PanelFailed } from "./_components/DashboardPanel/DashboardPanel";
import { DonutChart, Gauge } from "./_components/DonutChart/DonutChart";
import { PairBars } from "./_components/PairBars/PairBars";
import { RailLayout } from "./_components/RailLayout/RailLayout";
import { TodoList, type Todo } from "./_components/TodoList/TodoList";
import { TrendChart } from "./_components/TrendChart/TrendChart";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "대시보드" };

const usd = (value: number | null | undefined) => (value == null ? "—" : `$${value.toFixed(2)}`);
const one = (value: number) => (Math.round(value * 10) / 10).toLocaleString("ko-KR");
/** 그래프에 보일 날수. 7일 평균을 처음 날부터 채우려고 90일을 읽는다 */
const TREND_DAYS = 30;
/** 면접 막대는 날이 많으면 가늘어져 2주만 본다 */
const INTERVIEW_DAYS = 14;
const RECENT = 5;

/** 늘면 좋은 값의 변화. 오르면 초록, 내리면 빨강이고 화살표와 글이 함께 있다 */
function Change({ diff, against }: { diff: number | undefined; against: string }) {
  if (diff === undefined) return null;
  const tone = diff > 0 ? styles.up : diff < 0 ? styles.down : undefined;
  return (
    <li className={cn(styles.change, tone)}>
      {diff !== 0 && <Icon name={diff > 0 ? "up" : "down"} size={14} />}
      <span>{against}</span>
      <b>{diff === 0 ? "같아요" : `${formatCount(Math.abs(diff))}명 ${diff > 0 ? "늘었어요" : "줄었어요"}`}</b>
    </li>
  );
}

/** 새 API 없이 각 화면의 조회를 모은다. 하나가 실패해도 나머지 칸은 보인다 */
export default async function AdminDashboardPage() {
  await requireAdmin(PATHS.admin);
  const today = todayInSeoul(new Date());
  const errorQuery = { level: "ERROR" as const, source: null, since: today, until: today, page: 1 };
  const recentErrorQuery = { ...errorQuery, since: "", until: "" };
  const [questions, errors, recentErrors, tokens, members, usage, audits] = await Promise.allSettled([
    getQuestionCounts(),
    getErrorLogs(errorQuery),
    getErrorLogs(recentErrorQuery),
    getTokenOverview("week"),
    getMemberSummary(),
    getUsage("quarter"),
    getAuditLogs({ actorId: null, action: null, since: "", until: "", page: 1 }),
  ]);
  const ok = <T,>(result: PromiseSettledResult<T>) => (result.status === "fulfilled" ? result.value : null);
  const days = ok(usage);
  const budget = ok(tokens);
  const bank = ok(questions);
  const summary = ok(members);

  const averages = movingAverage((days ?? []).map((day) => day.activeMembers));
  const trend = (days ?? []).map((day, index) => ({ day: day.date, value: day.activeMembers, average: averages[index] })).slice(-TREND_DAYS);
  const active = (back: number) => days?.at(-1 - back)?.activeMembers;
  const activeToday = active(0);
  const diff = (back: number) => (activeToday === undefined || active(back) === undefined ? undefined : activeToday - active(back)!);

  const todos: Todo[] = [
    { label: "오늘 오류", icon: "error", href: errorLogsHref(errorQuery), count: ok(errors)?.total ?? null, tone: "danger" },
    { label: "승인 대기 질문", icon: "file", href: tabHref("pending"), count: bank?.pending ?? null, tone: "warning" },
    { label: "처리 대기 신고", icon: "alert", href: tabHref("reports"), count: bank?.reports ?? null, tone: "warning" },
  ];

  const interviewDays = (days ?? []).slice(-INTERVIEW_DAYS);
  const started = interviewDays.reduce((sum, day) => sum + day.interviewsStarted, 0);
  const completed = interviewDays.reduce((sum, day) => sum + day.interviewsCompleted, 0);
  const rate = completionRate(started, completed);
  const activeBudget = budget?.providers.find((provider) => provider.active);
  const budgetRatio = activeBudget?.budgetUsd && activeBudget.spentUsd !== null ? activeBudget.spentUsd / activeBudget.budgetUsd : null;
  const budgetText = budget ? budgetFigure(budget.providers) : null;
  const weekRequests = budget?.usage.providers.reduce((sum, provider) => sum + provider.requests, 0);
  const errorItems = ok(recentErrors)?.items.slice(0, RECENT);
  const auditItems = ok(audits)?.items.slice(0, RECENT);

  return (
    <AdminPage title="대시보드" description="서비스 이용 흐름과 오늘 처리할 일을 한눈에 봐요." today={today}>
      <RailLayout railLabel="처리할 일과 운영 현황" rail={
        <>
          <DashboardPanel title="처리할 일" icon="bell" href={tabHref("pending")} more="질문 관리">
            <TodoList items={todos} />
          </DashboardPanel>

          <DashboardPanel title="AI 예산 · 이번 달" icon="gear" href={PATHS.adminAiTokens} more="AI 모델·비용">
            {budgetText ? (
              <div className={styles.budget}>
                <Gauge name="이번 달 AI 예산 사용률" ratio={budgetRatio} value={budgetText.value}
                  label={budgetText.tone === "danger" ? "예산 초과" : budgetText.tone === "warning" ? "주의" : "사용"} tone={budgetText.tone} />
                <dl className={styles.facts}>
                  <div><dt>쓰는 모델</dt><dd>{activeBudget?.label ?? "없음"}</dd></div>
                  <div><dt>쓴 돈 / 예산</dt><dd>{usd(activeBudget?.spentUsd)} / {activeBudget?.budgetUsd == null ? "없음" : usd(activeBudget.budgetUsd)}</dd></div>
                  <div><dt>최근 7일 요청</dt><dd>{weekRequests === undefined ? "—" : `${formatCount(weekRequests)}회`}</dd></div>
                </dl>
              </div>
            ) : <PanelFailed />}
          </DashboardPanel>

          <DashboardPanel title="문제은행" icon="folder" href={PATHS.adminQuestions} more="질문 관리">
            {bank ? (
              <DonutChart name="문제은행 질문" unit="개" center={{ value: formatCount(bank.bank), label: "전체" }}
                slices={[{ label: "CS", value: bank.cs }, { label: "인성", value: bank.personality }]} />
            ) : <PanelFailed />}
          </DashboardPanel>

          <DashboardPanel title="최근 관리자 조치" icon="clock" href={PATHS.adminAuditLogs} more="관리자 이력">
            {auditItems ? (
              auditItems.length === 0 ? <p className={styles.empty}>아직 남은 조치가 없어요.</p> : (
                <ul className={styles.feed}>
                  {auditItems.map((log) => (
                    <li key={log.id}>
                      <span className={styles.feedHead}>
                        <strong>{AUDIT_ACTION_LABEL[log.action]}</strong>
                        <time dateTime={log.at} className={styles.muted}>{errorLogTime(log.at).slice(5, 16)}</time>
                      </span>
                      <span className={styles.muted}>{log.actor ?? "탈퇴한 관리자"}{log.target ? ` → ${log.target}` : ""}</span>
                    </li>
                  ))}
                </ul>
              )
            ) : <PanelFailed />}
          </DashboardPanel>
        </>
      }>
        <DashboardPanel title="활성 회원" icon="users" href={PATHS.adminUsage} more="이용 통계">
          {days && activeToday !== undefined ? (
            <>
              <div className={styles.hero}>
                <div>
                  <p className={styles.heroLabel}>오늘</p>
                  <p className={styles.big}>{formatCount(activeToday)}<span>명</span></p>
                </div>
                <ul className={styles.changes}>
                  <Change diff={diff(1)} against="어제보다" />
                  <Change diff={diff(7)} against="지난주 같은 요일보다" />
                </ul>
              </div>
              <dl className={styles.stats}>
                <div><dt>7일 평균</dt><dd>{one(averages.at(-1) ?? 0)}명</dd></div>
                <div><dt>이번 주 가입</dt><dd>{summary ? `${formatCount(summary.joinedThisWeek)}명` : "—"}</dd></div>
                <div><dt>이번 달 면접</dt><dd>{summary ? `${formatCount(summary.interviewsThisMonth)}회` : "—"}</dd></div>
              </dl>
              <TrendChart name="활성 회원 최근 30일" unit="명" points={trend} />
            </>
          ) : <PanelFailed />}
        </DashboardPanel>

        <DashboardPanel title="면접 시작·완료 · 최근 2주" icon="video" href={PATHS.adminUsage} more="이용 통계">
          {days ? (
            <>
              <PairBars name="면접 시작과 완료" unit="회" series={["시작", "완료"]}
                days={interviewDays.map((day) => ({ day: day.date, values: [day.interviewsStarted, day.interviewsCompleted] }))} />
              <p className={styles.caption}>완료율 <strong>{rate === null ? "—" : `${Math.round(rate * 100)}%`}</strong> · 시작한 면접 중 끝까지 마친 비율</p>
            </>
          ) : <PanelFailed />}
        </DashboardPanel>

        <DashboardPanel title="최근 오류" icon="error" href={errorLogsHref(recentErrorQuery)} more="오류 로그">
          {errorItems ? (
            errorItems.length === 0 ? <p className={styles.empty}>최근 14일 동안 오류가 없어요.</p> : (
              <table className={styles.table}>
                <thead><tr><th className={styles.time}>시각</th><th className={styles.source}>출처</th><th>내용</th></tr></thead>
                <tbody>
                  {errorItems.map((log) => (
                    <tr key={log.id}>
                      <td className={styles.muted}><time dateTime={log.at}>{errorLogTime(log.at).slice(5, 16)}</time></td>
                      <td><span className={styles.chip}>{ERROR_SOURCE_LABEL[log.source]}</span></td>
                      <td className={styles.clip} title={log.message}>{log.message}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )
          ) : <PanelFailed />}
        </DashboardPanel>
      </RailLayout>
    </AdminPage>
  );
}
