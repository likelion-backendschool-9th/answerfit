"use client";

import { axisTicks } from "@/features/admin/dashboard";
import { cumulative } from "@/features/admin/usage";
import { formatCount, formatDay } from "@/features/aitoken/rules";
import { useWidth } from "@/features/admin/useWidth";
import { cn } from "@/lib/cn";
import styles from "./CumulativeLines.module.css";

type Day = { /** YYYY-MM-DD */ day: string; values: [number, number] };
type Props = { name: string; unit: string; series: [string, string]; days: Day[]; /** 그래프 높이(px) */ height?: number };

/** 재기 전 폭. 높이는 폭과 상관없이 H(px)로 둔다 */
const FALLBACK_W = 640;
const DEFAULT_H = 200;
const PAD = { top: 10, right: 12, bottom: 26, left: 36 };

/**
 * 하루 몇 명 안 되는 값은 날마다 세우면 들쭉날쭉해 흐름이 안 보여, 기간 첫날부터 쌓은 두 선으로 그린다.
 * 두 선 사이가 그날까지의 순증이다. 날에 마우스를 올리면 그날 값과 누적을 보인다
 */
export function CumulativeLines({ name, unit, series, days, height: H = DEFAULT_H }: Props) {
  const [figure, W] = useWidth<HTMLElement>(FALLBACK_W);
  if (days.length === 0) return <p className={styles.empty}>아직 기록이 없어요.</p>;

  const lines = [0, 1].map((index) => cumulative(days.map((day) => day.values[index])));
  const ticks = axisTicks(Math.max(...lines[0], ...lines[1]));
  const top = ticks[ticks.length - 1];
  const plotW = W - PAD.left - PAD.right;
  const plotH = H - PAD.top - PAD.bottom;
  const last = days.length - 1;
  const x = (index: number) => PAD.left + (last === 0 ? plotW / 2 : (plotW * index) / last);
  const y = (value: number) => PAD.top + plotH - (value / top) * plotH;
  const slot = plotW / days.length;
  const labels = [0, Math.floor(last / 2), last].filter((index, at, all) => all.indexOf(index) === at);

  return (
    <figure className={styles.figure} ref={figure}>
      <ul className={styles.legend}>
        {series.map((label, index) => (
          <li key={label}>
            <span className={cn(styles.key, styles[`line${index + 1}`])} aria-hidden="true" />
            {label} 누적
          </li>
        ))}
      </ul>
      <svg viewBox={`0 0 ${W} ${H}`} className={styles.svg} role="img"
        aria-label={`${name}: ${series.map((label, index) => `${label} ${formatCount(lines[index][last])}${unit}`).join(", ")}`}>
        {ticks.map((tick) => (
          <g key={tick} className={styles.grid}>
            <line x1={PAD.left} x2={W - PAD.right} y1={y(tick)} y2={y(tick)} />
            <text x={PAD.left - 8} y={y(tick)} textAnchor="end" dominantBaseline="middle">{formatCount(tick)}</text>
          </g>
        ))}
        {days.map((day, index) => (
          <g key={day.day} className={styles.day}>
            <title>{`${formatDay(day.day)} · ${series.map((label, which) => `${label} ${formatCount(day.values[which])}${unit}(누적 ${formatCount(lines[which][index])}${unit})`).join(", ")}`}</title>
            <rect x={x(index) - slot / 2} y={PAD.top} width={slot} height={plotH} className={styles.hit} />
          </g>
        ))}
        {lines.map((values, which) => (
          <g key={which} className={styles[`line${which + 1}`]}>
            <path d={values.map((value, index) => `${index === 0 ? "M" : "L"}${x(index)},${y(value)}`).join(" ")} />
            <circle cx={x(last)} cy={y(values[last])} r={3.5} />
          </g>
        ))}
        {labels.map((index) => (
          <text key={index} x={x(index)} y={H - 6} textAnchor={index === 0 ? "start" : index === last ? "end" : "middle"} className={styles.label}>
            {index === last ? "오늘" : formatDay(days[index].day)}
          </text>
        ))}
      </svg>
    </figure>
  );
}
