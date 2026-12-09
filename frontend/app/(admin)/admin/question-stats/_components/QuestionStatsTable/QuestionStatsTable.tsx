import Link from "next/link";
import type { ReactNode } from "react";
import { EXPERIENCE_UNIT_NAME } from "@/features/admin/rubric-units";
import { bankHref } from "@/features/admin/rules";
import type { QuestionStat, StatsKind } from "@/features/admin/types";
import { evasiveRate, questionSummary } from "@/features/admin/usage";
import { formatCount, MIN_SAMPLE } from "@/features/aitoken/rules";
import { StateBadge } from "../../../_components/StateBadge/StateBadge";
import styles from "./QuestionStatsTable.module.css";

const percent = (rate: number | null) => (rate === null ? "—" : `${Math.round(rate * 100)}%`);

/** 칸 안의 막대. 숫자만 늘어선 열을 훑어도 크고 작은 것이 바로 보인다 */
function Meter({ ratio, tone, children }: { ratio: number | null; tone: "count" | "score" | "miss"; children: ReactNode }) {
  return (
    <span className={styles.meter}>
      <span className={styles.track} aria-hidden="true">
        {ratio !== null && <span className={styles[tone]} style={{ width: `${Math.min(1, ratio) * 100}%` }} />}
      </span>
      <span className={styles.figure}>{children}</span>
    </span>
  );
}

/** 출제가 MIN_SAMPLE보다 적으면 값이 흔들려 흐리게 보이고 "표본 적음"을 붙인다 */
export function QuestionStatsTable({ kind, rows }: { kind: StatsKind; rows: QuestionStat[] }) {
  if (rows.length === 0) return <p className={styles.empty}>이 기간에 나온 질문이 없어요.</p>;
  const experience = kind === "experience";
  const summary = questionSummary(rows);
  const most = Math.max(...rows.map((row) => row.asked));
  return (
    <>
      <dl className={styles.summary}>
        <div><dt>나온 {experience ? "평가 단위" : "질문"}</dt><dd>{formatCount(rows.length)}개</dd></div>
        <div><dt>출제</dt><dd>{formatCount(summary.asked)}회</dd></div>
        <div><dt>평균 점수</dt><dd>{summary.averageScore === null ? "—" : summary.averageScore.toFixed(1)}</dd></div>
        <div><dt>답하지 못함</dt><dd>{percent(summary.evasiveRate)}</dd></div>
      </dl>
      <div className={styles.scroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              <th className={styles.rank}>순위</th>
              <th>{experience ? "평가 단위" : "질문"}</th>
              <th className={styles.num}>출제</th>
              <th className={styles.num}>평균 점수</th>
              <th className={styles.num}>답하지 못함</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((row, index) => {
              const few = row.asked < MIN_SAMPLE;
              return (
                <tr key={row.key} className={few ? styles.few : undefined}>
                  <td className={styles.rank}>{index + 1}</td>
                  <td>
                    <span className={styles.subject}>
                      {experience ? (
                        <span>{EXPERIENCE_UNIT_NAME[row.key] ?? row.key}</span>
                      ) : row.code ? (
                        <Link className={styles.link} href={bankHref({ kind, category: null, keyword: row.code, page: 1 })}>
                          <span className={styles.code}>{row.code}</span> {row.content}
                        </Link>
                      ) : (
                        <span>{row.content ?? "지워진 질문"}</span>
                      )}
                      {few && <StateBadge tone="muted">표본 적음</StateBadge>}
                    </span>
                  </td>
                  <td className={styles.num}><Meter ratio={row.asked / most} tone="count">{formatCount(row.asked)}</Meter></td>
                  <td className={styles.num}><Meter ratio={row.averageScore === null ? null : row.averageScore / 100} tone="score">{row.averageScore === null ? "—" : row.averageScore.toFixed(1)}</Meter></td>
                  <td className={styles.num}><Meter ratio={evasiveRate(row.answered, row.evasive)} tone="miss">{percent(evasiveRate(row.answered, row.evasive))}</Meter></td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      <p className={styles.note}>
        평균 점수는 평가를 마친 답변만 100점 기준으로 봐요. 답하지 못함은 답한 것 중 &quot;모르겠습니다&quot; 같은 회피나 관련 경험이 없다는 답의 비율이에요. 출제 {MIN_SAMPLE}회 미만은 흐리게 보여요.
      </p>
    </>
  );
}
