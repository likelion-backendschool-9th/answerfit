"use client";

import { axisTicks } from "@/features/admin/dashboard";
import { formatCount, formatDay } from "@/features/aitoken/rules";
import { useWidth } from "@/features/admin/useWidth";
import { cn } from "@/lib/cn";
import styles from "./PairBars.module.css";

type Day = { /** YYYY-MM-DD */ day: string; values: [number, number] };
type Props = { name: string; unit: string; series: [string, string]; days: Day[] };

/** 재기 전 폭. 높이는 폭과 상관없이 H(px)로 둔다 */
const FALLBACK_W = 720;
const H = 160;
const PAD = { top: 10, right: 8, bottom: 28, left: 32 };
const RADIUS = 3;

/** 바닥은 곧고 윗모서리만 둥근 막대 */
function bar(x: number, y: number, width: number, bottom: number) {
  const r = Math.min(RADIUS, width / 2, bottom - y);
  return `M${x},${bottom} V${y + r} Q${x},${y} ${x + r},${y} H${x + width - r} Q${x + width},${y} ${x + width},${y + r} V${bottom} Z`;
}

/** 날마다 두 값을 나란히 세운다. 범례가 계열 이름을, 막대에 마우스를 올리면 그날 두 값을 보인다 */
export function PairBars({ name, unit, series, days }: Props) {
  const [figure, W] = useWidth<HTMLElement>(FALLBACK_W);
  if (days.length === 0) return <p className={styles.empty}>아직 기록이 없어요.</p>;
  const ticks = axisTicks(Math.max(...days.flatMap((day) => day.values)));
  const top = ticks[ticks.length - 1];
  const plotW = W - PAD.left - PAD.right;
  const plotH = H - PAD.top - PAD.bottom;
  const slot = plotW / days.length;
  const width = Math.max(2, (slot - 6) / 2 - 1);
  const bottom = PAD.top + plotH;
  const y = (value: number) => bottom - (value / top) * plotH;
  const totals = series.map((_, index) => days.reduce((sum, day) => sum + day.values[index], 0));

  return (
    <figure className={styles.figure} ref={figure}>
      <ul className={styles.legend}>
        {series.map((label, index) => (
          <li key={label}>
            <span className={cn(styles.swatch, styles[`series${index + 1}`])} aria-hidden="true" />
            {label} <span className={styles.total}>{formatCount(totals[index])}{unit}</span>
          </li>
        ))}
      </ul>
      <svg viewBox={`0 0 ${W} ${H}`} className={styles.svg} role="img"
        aria-label={`${name}: ${series.map((label, index) => `${label} ${formatCount(totals[index])}${unit}`).join(", ")}`}>
        {ticks.map((tick) => (
          <g key={tick} className={styles.grid}>
            <line x1={PAD.left} x2={W - PAD.right} y1={y(tick)} y2={y(tick)} />
            <text x={PAD.left - 8} y={y(tick)} textAnchor="end" dominantBaseline="middle">{formatCount(tick)}</text>
          </g>
        ))}
        {days.map((day, index) => {
          const left = PAD.left + slot * index + 3;
          return (
            <g key={day.day} className={styles.day}>
              <title>{`${formatDay(day.day)} · ${series[0]} ${formatCount(day.values[0])}${unit}, ${series[1]} ${formatCount(day.values[1])}${unit}`}</title>
              <rect x={PAD.left + slot * index} y={PAD.top} width={slot} height={plotH} className={styles.hit} />
              {day.values.map((value, which) => value > 0 && (
                <path key={which} d={bar(left + which * (width + 2), y(value), width, bottom)} className={styles[`series${which + 1}`]} />
              ))}
            </g>
          );
        })}
        {[0, days.length - 1].map((index) => (
          <text key={index} x={PAD.left + slot * (index + 0.5)} y={H - 8} textAnchor="middle" className={styles.label}>
            {index === days.length - 1 ? "오늘" : formatDay(days[index].day)}
          </text>
        ))}
      </svg>
    </figure>
  );
}
