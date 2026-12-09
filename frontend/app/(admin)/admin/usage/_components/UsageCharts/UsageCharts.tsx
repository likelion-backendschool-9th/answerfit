import { completionRate, groupDays, usageTotals } from "@/features/admin/usage";
import type { UsageDay, UsageSummary } from "@/features/admin/types";
import { formatCount } from "@/features/aitoken/rules";
import { DashboardPanel } from "../../../_components/DashboardPanel/DashboardPanel";
import { TrendChart } from "../../../_components/TrendChart/TrendChart";
import { CumulativeLines } from "../CumulativeLines/CumulativeLines";
import { DayBars } from "../DayBars/DayBars";
import { CompanyPanel, ConversionPanel, FailurePanel, HeatmapPanel, ReturningPanel, TypePanel } from "../PeriodAnalysis/PeriodAnalysis";
import styles from "./UsageCharts.module.css";

/** 이보다 긴 기간의 면접은 주 단위로 묶는다. 날마다 세우면 막대가 너무 가늘다 */
const WEEKLY_AFTER = 31;
/** 큰 그래프는 옆에 쌓인 두 칸과 높이가 맞도록 키운다 */
const ACTIVE_H = 380;
const INTERVIEW_H = 230;
const percent = (rate: number | null) => (rate === null ? "—" : `${Math.round(rate * 100)}%`);

type Props = { title: string; days: UsageDay[]; /** days와 같은 순서의 활성 회원 7일 평균 */ averages: number[]; summary: UsageSummary };

/**
 * 관리자가 묻는 질문(누가 오나, 면접을 어떻게 하나, 언제 하나)으로 구역을 나눈다.
 * 구역마다 큰 그래프 하나와 옆에 쌓인 작은 칸을 섞어, 세로로만 늘어서지 않게 한다. 아래 표가 같은 값을 글로 보인다
 */
export function UsageCharts({ title, days, averages, summary }: Props) {
  const totals = usageTotals(days);
  const net = totals.signups - totals.withdrawals;
  const interviews = groupDays(days, days.length > WEEKLY_AFTER ? 7 : 1).map((group) => ({
    day: group[0].date,
    until: group.length > 1 ? group[group.length - 1].date : undefined,
    values: [group.reduce((sum, day) => sum + day.interviewsStarted, 0), group.reduce((sum, day) => sum + day.interviewsCompleted, 0)] as [number, number],
  }));
  return (
    <div className={styles.wrap}>
      <section className={styles.group} aria-labelledby="usage-members">
        <h2 id="usage-members" className={styles.heading}>회원 <span>누가 오나</span></h2>
        <div className={styles.split}>
          <DashboardPanel title="활성 회원" icon="users">
            <dl className={styles.facts}>
              <div><dt>하루 평균</dt><dd>{formatCount(totals.activeAverage)}명</dd></div>
              <div><dt>가장 많은 날</dt><dd>{formatCount(totals.activePeak)}명</dd></div>
            </dl>
            <TrendChart name={`활성 회원 ${title}`} unit="명" height={ACTIVE_H}
              points={days.map((day, index) => ({ day: day.date, value: day.activeMembers, average: averages[index] }))} />
          </DashboardPanel>
          <div className={styles.stack}>
            <DashboardPanel title="가입·탈퇴" icon="person">
              <dl className={styles.facts}>
                <div><dt>가입</dt><dd>{formatCount(totals.signups)}명</dd></div>
                <div><dt>탈퇴</dt><dd>{formatCount(totals.withdrawals)}명</dd></div>
                <div><dt>순증</dt><dd>{net > 0 ? "+" : ""}{formatCount(net)}명</dd></div>
              </dl>
              <CumulativeLines name="가입과 탈퇴" unit="명" series={["가입", "탈퇴"]} days={days.map((day) => ({ day: day.date, values: [day.signups, day.withdrawals] }))} />
            </DashboardPanel>
            <ReturningPanel summary={summary} />
          </div>
        </div>
      </section>

      <section className={styles.group} aria-labelledby="usage-interviews">
        <h2 id="usage-interviews" className={styles.heading}>면접 <span>어떻게 하나</span></h2>
        <div className={styles.split}>
          <DashboardPanel title={days.length > WEEKLY_AFTER ? "면접 시작·완료 · 주별" : "면접 시작·완료 · 날별"} icon="video">
            <dl className={styles.facts}>
              <div><dt>시작</dt><dd>{formatCount(totals.started)}회</dd></div>
              <div><dt>완료</dt><dd>{formatCount(totals.completed)}회</dd></div>
              <div><dt>완료율</dt><dd>{percent(totals.rate)}</dd></div>
            </dl>
            <DayBars name="면접 시작과 완료" unit="회" series={["시작", "그중 완료"]} bins={interviews} height={INTERVIEW_H} />
          </DashboardPanel>
          <div className={styles.stack}>
            <ConversionPanel summary={summary} />
            <FailurePanel summary={summary} />
          </div>
          <TypePanel summary={summary} />
          <CompanyPanel summary={summary} />
        </div>
      </section>

      <section className={styles.group} aria-labelledby="usage-hours">
        <h2 id="usage-hours" className={styles.heading}>시간대 <span>언제 하나</span></h2>
        <HeatmapPanel summary={summary} />
      </section>

      <details className={styles.table}>
        <summary>날짜별 표로 보기</summary>
        <div className={styles.scroll}>
          <table>
            <thead>
              <tr>
                <th>날짜</th>
                <th>활성 회원</th>
                <th>가입</th>
                <th>탈퇴</th>
                <th>면접 시작</th>
                <th>면접 완료</th>
                <th>완료율</th>
              </tr>
            </thead>
            <tbody>
              {[...days].reverse().map((day) => (
                <tr key={day.date}>
                  <td>{day.date}</td>
                  <td>{formatCount(day.activeMembers)}</td>
                  <td>{formatCount(day.signups)}</td>
                  <td>{formatCount(day.withdrawals)}</td>
                  <td>{formatCount(day.interviewsStarted)}</td>
                  <td>{formatCount(day.interviewsCompleted)}</td>
                  <td>{percent(completionRate(day.interviewsStarted, day.interviewsCompleted))}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </div>
  );
}
