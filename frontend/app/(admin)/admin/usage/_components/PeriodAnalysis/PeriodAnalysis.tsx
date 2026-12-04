import type { CSSProperties } from "react";
import type { UsageSummary } from "@/features/admin/types";
import { summaryRates } from "@/features/admin/usage";
import { formatCount } from "@/features/aitoken/rules";
import { cn } from "@/lib/cn";
import { DashboardPanel } from "../../../_components/DashboardPanel/DashboardPanel";
import { Gauge } from "../../../_components/DonutChart/DonutChart";
import styles from "./PeriodAnalysis.module.css";

const percent = (rate: number | null) => (rate === null ? "—" : `${Math.round(rate * 100)}%`);

const TYPES = [
  { key: "EXPERIENCE", label: "경험" },
  { key: "CS", label: "CS" },
  { key: "PERSONALITY", label: "인성" },
  { key: "PT", label: "PT" },
] as const;

const COMPANIES = [
  { key: "PRIVATE", label: "사기업" },
  { key: "PUBLIC", label: "공기업" },
] as const;

const WEEKDAYS = ["월", "화", "수", "목", "금", "토", "일"];
/** 실패율이 이보다 높으면 위험 색을 쓴다 */
const FAILURE_ALERT = 0.05;

/** 활성 회원 중 이틀 이상 온 비율. 한 번 써 보고 떠나는지 보인다 */
export function ReturningPanel({ summary }: { summary: UsageSummary }) {
  const rate = summaryRates(summary).returning;
  return (
    <DashboardPanel title="재방문" icon="retry">
      <figure className={styles.ring}>
        <Gauge name="재방문율" ratio={rate} value={percent(rate)} label="재방문" />
        <figcaption>활성 {formatCount(summary.activeMembers)}명 중 <b>{formatCount(summary.returningMembers)}명</b>이 이틀 이상 왔어요</figcaption>
      </figure>
    </DashboardPanel>
  );
}

/** 활성 회원 중 면접까지 간 비율 */
export function ConversionPanel({ summary }: { summary: UsageSummary }) {
  const rate = summaryRates(summary).conversion;
  return (
    <DashboardPanel title="면접 전환" icon="trend">
      <figure className={styles.ring}>
        <Gauge name="면접 전환율" ratio={rate} value={percent(rate)} label="전환" />
        <figcaption>활성 {formatCount(summary.activeMembers)}명 중 <b>{formatCount(summary.interviewers)}명</b>이 면접을 시작했어요</figcaption>
      </figure>
    </DashboardPanel>
  );
}

/** 분석이 끝난 회차 중 실패. 기준을 넘으면 빨강이다 */
export function FailurePanel({ summary }: { summary: UsageSummary }) {
  const rate = summaryRates(summary).failure;
  const failed = summary.statuses.ANALYSIS_FAILED ?? 0;
  return (
    <DashboardPanel title="분석 실패율" icon="alert">
      <p className={cn(styles.failure, rate !== null && rate > FAILURE_ALERT && styles.danger)}>{percent(rate)}</p>
      <p className={styles.note}>실패 {formatCount(failed)}회 · 분석이 끝난 회차 기준. {Math.round(FAILURE_ALERT * 100)}%를 넘으면 빨강이에요.</p>
    </DashboardPanel>
  );
}

/** 경험·CS·인성·PT 섹션 수. 네 가지라 도넛보다 길이 비교가 쉬운 가로 막대로 보인다 */
export function TypePanel({ summary }: { summary: UsageSummary }) {
  const types = TYPES.map((type) => ({ ...type, count: summary.interviewTypes[type.key] ?? 0 }));
  const sections = types.reduce((sum, type) => sum + type.count, 0);
  const most = Math.max(1, ...types.map((type) => type.count));
  return (
    <DashboardPanel title="면접 유형" icon="chart">
      {sections === 0 ? <p className={styles.empty}>이 기간에 시작한 면접이 없어요.</p> : (
        <ul className={styles.bars}>
          {types.map((type) => (
            <li key={type.key}>
              <span className={styles.barLabel}>{type.label}</span>
              <span className={styles.track} aria-hidden="true"><span style={{ width: `${(type.count / most) * 100}%` }} /></span>
              <span className={styles.barValue}>{formatCount(type.count)} <small>{percent(type.count / sections)}</small></span>
            </li>
          ))}
        </ul>
      )}
      <p className={cn(styles.note, styles.end)}>한 회차에 유형을 여럿 묶으면 유형마다 셉니다.</p>
    </DashboardPanel>
  );
}

/** 사기업·공기업 회차 비율 */
export function CompanyPanel({ summary }: { summary: UsageSummary }) {
  const companies = COMPANIES.map((company) => ({ ...company, count: summary.companyTypes[company.key] ?? 0 }));
  const sessions = companies.reduce((sum, company) => sum + company.count, 0);
  return (
    <DashboardPanel title="회사 유형" icon="building">
      {sessions === 0 ? <p className={styles.empty}>이 기간에 시작한 면접이 없어요.</p> : (
        <>
          <div className={styles.split} role="img" aria-label={companies.map((company) => `${company.label} ${company.count}회`).join(", ")}>
            {companies.map((company, index) => company.count > 0 && (
              <span key={company.key} className={styles[`company${index + 1}`]} style={{ flexGrow: company.count }} />
            ))}
          </div>
          <ul className={styles.legend}>
            {companies.map((company, index) => (
              <li key={company.key}>
                <span className={cn(styles.swatch, styles[`company${index + 1}`])} aria-hidden="true" />
                {company.label} <b>{formatCount(company.count)}회</b> {percent(company.count / sessions)}
              </li>
            ))}
          </ul>
        </>
      )}
    </DashboardPanel>
  );
}

/** 요일·시간대 히트맵을 담은 칸 */
export function HeatmapPanel({ summary }: { summary: UsageSummary }) {
  return (
    <DashboardPanel title="면접 시작 요일·시간대" icon="clock">
      <Heatmap grid={summary.startsByWeekdayHour} />
    </DashboardPanel>
  );
}

/** 요일 7줄 × 24시간. 진할수록 많이 시작했다. 칸에 마우스를 올리면 수를 보인다 */
function Heatmap({ grid }: { grid: number[][] }) {
  const max = Math.max(0, ...grid.flat());
  if (max === 0) return <p className={styles.empty}>이 기간에 시작한 면접이 없어요.</p>;
  return (
    <div className={styles.heat}>
      <div className={styles.heatGrid} role="table" aria-label="요일·시간대별 면접 시작 수">
        <span aria-hidden="true" />
        {Array.from({ length: 24 }, (_, hour) => (
          <span key={hour} className={styles.hour} aria-hidden="true">{hour % 3 === 0 ? hour : ""}</span>
        ))}
        <span className={styles.total} aria-hidden="true">합계</span>
        {grid.map((row, weekday) => (
          <div key={weekday} role="row" className={styles.row}>
            <span role="rowheader" className={styles.weekday}>{WEEKDAYS[weekday]}</span>
            {row.map((count, hour) => (
              <span key={hour} role="cell" className={styles.cell} title={`${WEEKDAYS[weekday]}요일 ${hour}시 · ${formatCount(count)}회`}
                style={{ "--level": count === 0 ? 0 : 0.15 + (count / max) * 0.85 } as CSSProperties}>
                <span className={styles.srOnly}>{`${hour}시 ${count}회`}</span>
              </span>
            ))}
            <span className={styles.total}>{formatCount(row.reduce((sum, count) => sum + count, 0))}</span>
          </div>
        ))}
      </div>
      <p className={styles.scale} aria-hidden="true">
        적음 <span className={styles.ramp} /> 많음 · 가장 많은 칸 {formatCount(max)}회
      </p>
    </div>
  );
}
