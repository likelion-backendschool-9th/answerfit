import { compare, formatCount, formatDay, formatRate, formatSmallUsd, MIN_SAMPLE, perRequest, periods, taskLabel, tokensPerRequest } from "@/features/aitoken/rules";
import type { AiProvider, DayUsage, ProviderUsage, TaskUsage, UsageReport as Report } from "@/features/aitoken/types";
import type { ReactNode } from "react";
import { StateBadge } from "../../../_components/StateBadge/StateBadge";
import styles from "./UsageReport.module.css";

const LABELS: Record<AiProvider, string> = { anthropic: "Claude", openai: "GPT" };
const ORDER: AiProvider[] = ["anthropic", "openai"];
const COLOR: Record<AiProvider, string> = { anthropic: styles.claude, openai: styles.gpt };

/** 한 번에 한 모델만 쓰므로 같은 시간대가 아니라 요청 1건당 값으로 두 모델을 비교한다 */
export function UsageReport({ usage }: { usage: Report }) {
  return (
    <div className={styles.report}>
      <Periods days={usage.days} />
      <ProviderTables providers={usage.providers} />
      <TaskTable tasks={usage.tasks} />
    </div>
  );
}

/** 언제 어느 모델로 바꿨는지: 구간 막대와 구간 목록 */
function Periods({ days }: { days: DayUsage[] }) {
  const list = periods(days);
  const total = days.length;
  return (
    <section aria-labelledby="periods-title">
      <h3 id="periods-title" className={styles.blockTitle}>
        모델 사용 기간
      </h3>
      {list.length === 0 ? (
        <p className={styles.muted}>이 기간에 처리한 요청이 없어요.</p>
      ) : (
        <>
          <div className={styles.bar} aria-hidden="true">
            {list.map((period) => (
              <span key={period.from} className={`${styles.segment} ${COLOR[period.provider]}`} style={{ flexGrow: period.days }} title={`${LABELS[period.provider]} ${formatDay(period.from)} ~ ${formatDay(period.to)}`}>
                {period.days / total >= 0.12 && LABELS[period.provider]}
              </span>
            ))}
          </div>
          <p className={styles.edges} aria-hidden="true">
            <span>{formatDay(days[0].day)}</span>
            <span>오늘</span>
          </p>
          <ol className={styles.periods}>
            {[...list].reverse().map((period, index) => (
              <li key={period.from}>
                <span className={styles.periodName}>
                  <span className={`${styles.swatch} ${COLOR[period.provider]}`} aria-hidden="true" /> {LABELS[period.provider]}
                </span>
                <span>
                  {formatDay(period.from)} ~ {index === 0 ? "오늘" : formatDay(period.to)}
                </span>
                <span className={styles.num}>{formatCount(period.days)}일</span>
                <span className={styles.num}>{formatCount(period.requests)}건</span>
              </li>
            ))}
          </ol>
        </>
      )}
    </section>
  );
}

/** 왼쪽은 요청 수와 비용, 오른쪽은 요청당 토큰과 실패율 */
function ProviderTables({ providers }: { providers: ProviderUsage[] }) {
  return (
    <section aria-labelledby="per-request-title">
      <h3 id="per-request-title" className={styles.blockTitle}>
        모델별 요청당 사용량
      </h3>
      <div className={styles.split}>
        <SplitTable
          caption="요청·비용"
          heads={["요청 수", "건당 비용*"]}
          providers={providers}
          cells={({ requests, costUsd }) => {
            const cost = costUsd === null ? null : perRequest(costUsd, requests);
            return [formatCount(requests), cost === null ? <span className={styles.muted}>—</span> : formatSmallUsd(cost)];
          }}
        />
        <SplitTable
          caption="토큰·실패율"
          heads={["요청당 입력", "요청당 출력", "재시도율", "최종 실패율"]}
          providers={providers}
          cells={({ requests, retried, failed, inputTokens, outputTokens }) => [
            tokens(inputTokens / requests),
            tokens(outputTokens / requests),
            formatRate(retried, requests),
            <span key="failed" className={failed > 0 ? styles.failed : undefined}>
              {formatRate(failed, requests)}
            </span>,
          ]}
        />
      </div>
      <p className={styles.note}>* 건당 비용은 제공자 집계 기간 비용 ÷ 서비스 요청 수로 낸 근사치임. 같은 조직 다른 앱 사용량·집계 지연(몇 시간)으로 오차 있을 수 있음. {MIN_SAMPLE}건 미만은 흐리게 표시함.</p>
    </section>
  );
}

type SplitProps = { caption: string; heads: string[]; providers: ProviderUsage[]; cells: (usage: ProviderUsage) => ReactNode[] };

function SplitTable({ caption, heads, providers, cells }: SplitProps) {
  return (
    <div className={styles.scroll}>
      <table className={styles.table}>
        <caption className={styles.caption}>{caption}</caption>
        <thead>
          <tr>
            <th className={styles.name}>모델</th>
            {heads.map((head) => (
              <th key={head}>{head}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {providers.map((usage) => {
            const few = usage.requests > 0 && usage.requests < MIN_SAMPLE;
            return (
              <tr key={usage.provider} className={few ? styles.few : undefined}>
                <th scope="row">
                  <span className={`${styles.swatch} ${COLOR[usage.provider]}`} aria-hidden="true" /> {LABELS[usage.provider]}
                  {few && <StateBadge tone="muted">표본 적음</StateBadge>}
                </th>
                {usage.requests === 0 ? (
                  <td colSpan={heads.length} className={styles.unused}>
                    이 기간에 쓰지 않았어요
                  </td>
                ) : (
                  cells(usage).map((cell, index) => <td key={heads[index]}>{cell}</td>)
                )}
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

function TaskTable({ tasks }: { tasks: TaskUsage[] }) {
  return (
    <section aria-labelledby="per-task-title">
      <h3 id="per-task-title" className={styles.blockTitle}>
        작업별 요청당 토큰 <span className={styles.sub}>입력+출력</span>
      </h3>
      {tasks.length === 0 ? (
        <p className={styles.muted}>이 기간에 처리한 요청이 없어요.</p>
      ) : (
        <div className={styles.scroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th className={styles.name}>작업</th>
                {ORDER.map((provider) => (
                  <th key={provider}>{LABELS[provider]}</th>
                ))}
                <th>차이</th>
              </tr>
            </thead>
            <tbody>
              {tasks.map(({ task, providers }) => {
                const [a, b] = ORDER.map((provider) => providers[provider]);
                const result = compare(a ? tokensPerRequest(a) : null, b ? tokensPerRequest(b) : null);
                const fair = a && b && a.requests >= MIN_SAMPLE && b.requests >= MIN_SAMPLE;
                return (
                  <tr key={task}>
                    <th scope="row">{taskLabel(task)}</th>
                    {[a, b].map((stat, index) => (
                      <td key={ORDER[index]} className={stat && stat.requests < MIN_SAMPLE ? styles.fewCell : undefined}>
                        {stat ? (
                          <>
                            {tokens(tokensPerRequest(stat) ?? 0)} <span className={styles.count}>{formatCount(stat.requests)}건</span>
                          </>
                        ) : (
                          <span className={styles.muted}>—</span>
                        )}
                      </td>
                    ))}
                    <td>
                      {result === null ? (
                        <span className={styles.muted}>—</span>
                      ) : result.diff === 0 ? (
                        "같음"
                      ) : (
                        <span className={fair ? undefined : styles.muted}>
                          {LABELS[ORDER[result.more === "a" ? 0 : 1]]}가 {result.diff}% 더 씀
                        </span>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
      <p className={styles.note}>한쪽 모델만 처리한 작업은 비교 안 함. 어느 쪽이든 {MIN_SAMPLE}건 미만이면 차이를 흐리게 표시함.</p>
    </section>
  );
}

const tokens = (value: number) => `${formatCount(Math.round(value))} 토큰`;
