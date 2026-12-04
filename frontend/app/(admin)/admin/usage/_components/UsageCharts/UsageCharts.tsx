import { completionRate, usageTotals } from "@/features/admin/usage";
import type { UsageDay } from "@/features/admin/types";
import { formatCount, formatDay } from "@/features/aitoken/rules";
import styles from "./UsageCharts.module.css";

const percent = (rate: number | null) => (rate === null ? "—" : `${Math.round(rate * 100)}%`);

type Series = { title: string; unit: string; value: (day: UsageDay) => number | null; format: (value: number) => string; max?: number; line?: boolean };

const SERIES: Series[] = [
  { title: "활성 회원", unit: "명", value: (day) => day.activeMembers, format: formatCount, line: true },
  { title: "가입", unit: "명", value: (day) => day.signups, format: formatCount },
  { title: "탈퇴", unit: "명", value: (day) => day.withdrawals, format: formatCount },
  { title: "면접 시작", unit: "회", value: (day) => day.interviewsStarted, format: formatCount },
  { title: "면접 완료율", unit: "", value: (day) => completionRate(day.interviewsStarted, day.interviewsCompleted), format: (rate) => percent(rate), max: 1 },
];

/** 단위가 다른 값을 한 축에 겹치지 않고 지표마다 작은 그래프로 나눈다. 아래 표가 같은 값을 글로 보인다 */
export function UsageCharts({ days }: { days: UsageDay[] }) {
  const totals = usageTotals(days);
  const tiles = [
    { label: "가입", value: `${formatCount(totals.signups)}명` },
    { label: "탈퇴", value: `${formatCount(totals.withdrawals)}명` },
    { label: "하루 평균 활성 회원", value: `${formatCount(totals.activeAverage)}명`, note: `가장 많은 날 ${formatCount(totals.activePeak)}명` },
    { label: "면접 시작", value: `${formatCount(totals.started)}회`, note: `완료 ${formatCount(totals.completed)}회` },
    { label: "면접 완료율", value: percent(totals.rate), note: "시작한 면접 중 완료" },
  ];
  return (
    <div className={styles.wrap}>
      <ul className={styles.tiles}>
        {tiles.map(({ label, value, note }) => (
          <li key={label} className={styles.tile}>
            <span className={styles.label}>{label}</span>
            <span className={styles.value}>{value}</span>
            {note && <span className={styles.label}>{note}</span>}
          </li>
        ))}
      </ul>
      <div className={styles.charts}>
        {SERIES.map((series) => (
          <Bars key={series.title} series={series} days={days} />
        ))}
      </div>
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

/** 날마다 마우스를 올리면 날짜와 값을 보인다. 이어지는 추이(활성 회원)는 꺾은선, 하루 단위 건수는 막대로 그린다 */
function Bars({ series, days }: { series: Series; days: UsageDay[] }) {
  const values = days.map(series.value);
  const max = series.max ?? Math.max(1, ...values.map((value) => value ?? 0));
  const tip = (day: UsageDay, value: number | null) => `${formatDay(day.date)} · ${value === null ? "시작한 면접 없음" : series.format(value) + series.unit}`;
  return (
    <figure className={styles.chart}>
      <figcaption className={styles.chartHead}>
        <span className={styles.chartTitle}>{series.title}</span>
        <span className={styles.axis}>최대 {series.format(max)}{series.unit}</span>
      </figcaption>
      <div className={styles.plot} aria-hidden="true">
        {series.line && (
          <svg className={styles.line} viewBox={`0 0 ${days.length} 100`} preserveAspectRatio="none">
            <polyline points={values.map((value, index) => `${index + 0.5},${100 - ((value ?? 0) / max) * 100}`).join(" ")} />
          </svg>
        )}
        {days.map((day, index) => {
          const value = values[index];
          return (
            <span key={day.date} className={styles.slot} title={tip(day, value)}>
              {!series.line && value !== null && value > 0 && <span className={styles.bar} style={{ height: `${(value / max) * 100}%` }} />}
            </span>
          );
        })}
      </div>
      {days.length > 0 && (
        <p className={styles.edges} aria-hidden="true">
          <span>{formatDay(days[0].date)}</span>
          <span>오늘</span>
        </p>
      )}
    </figure>
  );
}
