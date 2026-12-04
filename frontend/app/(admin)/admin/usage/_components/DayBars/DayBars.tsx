"use client";

import { axisTicks } from "@/features/admin/dashboard";
import { formatCount, formatDay } from "@/features/aitoken/rules";
import { useWidth } from "@/features/admin/useWidth";
import { cn } from "@/lib/cn";
import styles from "./DayBars.module.css";

/** 하루 또는 여러 날의 묶음. until이 있으면 day부터 until까지다 */
type Bin = { /** YYYY-MM-DD */ day: string; until?: string; /** [전체, 그중 일부] */ values: [number, number] };
type Props = { name: string; unit: string; series: [string, string]; bins: Bin[]; /** 그래프 높이(px) */ height?: number };

/** 재기 전 폭. 높이는 폭과 상관없이 H(px)로 둔다 */
const FALLBACK_W = 640;
const DEFAULT_H = 200;
const PAD = { top: 10, right: 8, bottom: 26, left: 32 };
const RADIUS = 2;

/** 바닥은 곧고 윗모서리만 둥근 막대 */
function bar(x: number, width: number, bottom: number, top: number) {
  const r = Math.min(RADIUS, width / 2, bottom - top);
  return `M${x},${bottom} V${top + r} Q${x},${top} ${x + r},${top} H${x + width - r} Q${x + width},${top} ${x + width},${top + r} V${bottom} Z`;
}

const span = (bin: Bin) => (bin.until && bin.until !== bin.day ? `${formatDay(bin.day)}~${formatDay(bin.until)}` : formatDay(bin.day));

/**
 * 둘째 값이 첫 값의 일부(시작 중 완료)라 같은 막대 안에 겹친다. 옅은 부분이 남은 몫이라 비율이 바로 보인다.
 * 막대에 마우스를 올리면 그 기간의 두 값과 비율을 보인다
 */
export function DayBars({ name, unit, series, bins, height: H = DEFAULT_H }: Props) {
  const [figure, W] = useWidth<HTMLElement>(FALLBACK_W);
  if (bins.length === 0) return <p className={styles.empty}>아직 기록이 없어요.</p>;

  const plotW = W - PAD.left - PAD.right;
  const plotH = H - PAD.top - PAD.bottom;
  const ticks = axisTicks(Math.max(...bins.map((bin) => bin.values[0])));
  const top = ticks[ticks.length - 1];
  const bottom = PAD.top + plotH;
  const y = (value: number) => bottom - (value / top) * plotH;
  const slot = plotW / bins.length;
  const width = Math.min(28, Math.max(2, slot * 0.66));
  const last = bins.length - 1;
  const labels = [0, Math.floor(last / 2), last].filter((index, at, all) => all.indexOf(index) === at);

  return (
    <figure className={styles.figure} ref={figure}>
      <ul className={styles.legend}>
        {series.map((label, index) => (
          <li key={label}>
            <span className={cn(styles.swatch, styles[`part${index + 1}`])} aria-hidden="true" />
            {label}
          </li>
        ))}
      </ul>
      <svg viewBox={`0 0 ${W} ${H}`} className={styles.svg} role="img"
        aria-label={`${name}: ${series.map((label, index) => `${label} ${formatCount(bins.reduce((sum, bin) => sum + bin.values[index], 0))}${unit}`).join(", ")}`}>
        {ticks.map((tick) => (
          <g key={tick} className={styles.grid}>
            <line x1={PAD.left} x2={W - PAD.right} y1={y(tick)} y2={y(tick)} />
            <text x={PAD.left - 8} y={y(tick)} textAnchor="end" dominantBaseline="middle">{formatCount(tick)}</text>
          </g>
        ))}
        {bins.map((bin, index) => {
          const left = PAD.left + slot * index + (slot - width) / 2;
          const [whole, part] = bin.values;
          const rate = whole === 0 ? "" : ` (${Math.round((part / whole) * 100)}%)`;
          return (
            <g key={bin.day} className={styles.day}>
              <title>{`${span(bin)} · ${series[0]} ${formatCount(whole)}${unit}, ${series[1]} ${formatCount(part)}${unit}${rate}`}</title>
              <rect x={PAD.left + slot * index} y={PAD.top} width={slot} height={plotH} className={styles.hit} />
              {whole > 0 && <path d={bar(left, width, bottom, y(whole))} className={styles.part1} />}
              {part > 0 && <path d={bar(left, width, bottom, y(part))} className={styles.part2} />}
            </g>
          );
        })}
        {labels.map((index) => (
          <text key={index} x={PAD.left + slot * (index + 0.5)} y={H - 6} textAnchor="middle" className={styles.label}>
            {index === last ? (bins[last].until ? "최근 7일" : "오늘") : formatDay(bins[index].day)}
          </text>
        ))}
      </svg>
    </figure>
  );
}
