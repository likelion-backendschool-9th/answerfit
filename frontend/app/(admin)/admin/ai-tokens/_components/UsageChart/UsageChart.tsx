"use client";

import { useState } from "react";
import { axis, formatTokens, pointLabel, RANGES, seoulDay } from "@/features/aitoken/rules";
import type { ProviderTokens, TokenRange } from "@/features/aitoken/types";
import styles from "./UsageChart.module.css";

const WIDTH = 720;
const HEIGHT = 240;
const PAD = { top: 12, right: 8, bottom: 28, left: 48 };
/** 같은 구간의 막대 사이 2px, 구간 사이는 막대 하나 너비의 절반 */
const GAP = 2;
const SERIES_CLASS = [styles.series1, styles.series2];

type Props = { range: TokenRange; providers: ProviderTokens[] };

/** 제공자별 토큰(입력+출력)을 구간마다 나란히 놓는다. 표로도 볼 수 있다 */
export function UsageChart({ range, providers }: Props) {
  const [active, setActive] = useState<number | null>(null);
  if (providers.length === 0) return <p className={styles.empty}>서버에 제공자 관리자 키를 넣으면 사용량 그래프가 보여요.</p>;

  const points = providers[0].series;
  const total = (provider: ProviderTokens, index: number) => {
    const point = provider.series[index];
    return point ? point.inputTokens + point.outputTokens : 0;
  };
  const ticks = axis(Math.max(0, ...points.flatMap((_, index) => providers.map((provider) => total(provider, index)))));
  const top = ticks[ticks.length - 1];
  const plotWidth = WIDTH - PAD.left - PAD.right;
  const plotHeight = HEIGHT - PAD.top - PAD.bottom;
  const slot = plotWidth / points.length;
  const bar = Math.max(2, (slot * 0.7 - GAP * (providers.length - 1)) / providers.length);
  const y = (value: number) => PAD.top + plotHeight - (value / top) * plotHeight;
  const labelEvery = points.length > 12 ? 3 : 1;
  const current = active === null ? null : points[active];

  return (
    <div className={styles.chart}>
      <ul className={styles.legend}>
        {providers.map(({ provider, label }, index) => (
          <li key={provider}>
            <span className={`${styles.swatch} ${SERIES_CLASS[index]}`} aria-hidden="true" /> {label}
          </li>
        ))}
      </ul>
      <div className={styles.plot}>
        <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} role="img" aria-label={`${RANGES[range]} 동안의 제공자별 토큰 사용량. 아래 표에서 값을 볼 수 있어요.`} onMouseLeave={() => setActive(null)}>
          {ticks.map((tick) => (
            <g key={tick}>
              <line className={styles.grid} x1={PAD.left} x2={WIDTH - PAD.right} y1={y(tick)} y2={y(tick)} />
              <text className={styles.tick} x={PAD.left - 8} y={y(tick)} textAnchor="end" dominantBaseline="middle">
                {formatTokens(tick)}
              </text>
            </g>
          ))}
          {points.map((point, index) => {
            const left = PAD.left + slot * index + (slot - (bar * providers.length + GAP * (providers.length - 1))) / 2;
            return (
              <g key={point.start} className={styles.group} tabIndex={0} onMouseEnter={() => setActive(index)} onFocus={() => setActive(index)} onBlur={() => setActive(null)} aria-label={summary(providers, index, range)}>
                <rect className={styles.hit} x={PAD.left + slot * index} y={PAD.top} width={slot} height={plotHeight} />
                {providers.map((provider, series) => {
                  const value = total(provider, index);
                  return value > 0 ? <path key={provider.provider} className={SERIES_CLASS[series]} d={barPath(left + series * (bar + GAP), y(value), bar, y(0) - y(value))} /> : null;
                })}
                {index % labelEvery === 0 && (
                  <text className={styles.tick} x={PAD.left + slot * index + slot / 2} y={HEIGHT - 8} textAnchor="middle">
                    {pointLabel(point.start, range)}
                  </text>
                )}
              </g>
            );
          })}
          <line className={styles.baseline} x1={PAD.left} x2={WIDTH - PAD.right} y1={y(0)} y2={y(0)} />
        </svg>
        {current && active !== null && (
          <div className={styles.tooltip} style={{ left: `${((PAD.left + slot * (active + 0.5)) / WIDTH) * 100}%` }} aria-hidden="true">
            <p className={styles.when}>{when(current.start, range)}</p>
            {providers.map((provider, index) => (
              <p key={provider.provider} className={styles.row}>
                <span className={`${styles.swatch} ${SERIES_CLASS[index]}`} /> {provider.label} <strong>{formatTokens(total(provider, active))}</strong>
              </p>
            ))}
          </div>
        )}
      </div>
      <details className={styles.table}>
        <summary>표로 보기</summary>
        <table>
          <thead>
            <tr>
              <th scope="col">구간</th>
              {providers.map(({ provider, label }) => (
                <th key={provider} scope="col">
                  {label} 입력 / 출력
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {points.map((point, index) => (
              <tr key={point.start}>
                <th scope="row">{when(point.start, range)}</th>
                {providers.map((provider) => {
                  const value = provider.series[index];
                  return (
                    <td key={provider.provider}>
                      {(value?.inputTokens ?? 0).toLocaleString("ko-KR")} / {(value?.outputTokens ?? 0).toLocaleString("ko-KR")}
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </div>
  );
}

/** 막대 위쪽 모서리만 4px 둥글게 하고 바닥은 기준선에 붙인다 */
function barPath(x: number, top: number, width: number, height: number) {
  const r = Math.min(4, width / 2, height);
  const bottom = top + height;
  return `M${x},${bottom}V${top + r}Q${x},${top} ${x + r},${top}H${x + width - r}Q${x + width},${top} ${x + width},${top + r}V${bottom}Z`;
}

function when(start: string, range: TokenRange) {
  if (range === "day") return `${seoulDay(start)} ${pointLabel(start, range)}`;
  return range === "month" ? `${pointLabel(start, range)}부터 3일 (UTC)` : `${pointLabel(start, range)} (UTC)`;
}

function summary(providers: ProviderTokens[], index: number, range: TokenRange) {
  const start = providers[0].series[index]?.start ?? "";
  const values = providers.map((provider) => {
    const point = provider.series[index];
    return `${provider.label} ${formatTokens(point ? point.inputTokens + point.outputTokens : 0)} 토큰`;
  });
  return `${when(start, range)}: ${values.join(", ")}`;
}
