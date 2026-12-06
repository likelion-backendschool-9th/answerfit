"use client";

import { useState, type MouseEvent } from "react";
import { axisTicks, weekday } from "@/features/admin/dashboard";
import { formatCount, formatDay } from "@/features/aitoken/rules";
import { useWidth } from "@/features/admin/useWidth";
import styles from "./TrendChart.module.css";

type Point = { /** YYYY-MM-DD */ day: string; value: number; average: number };
type Props = { name: string; unit: string; points: Point[]; /** 그래프 높이(px) */ height?: number };

/** 재기 전 폭. 높이는 폭과 상관없이 H(px)로 둔다 */
const FALLBACK_W = 720;
const DEFAULT_H = 180;
const PAD = { top: 10, right: 12, bottom: 28, left: 32 };
const RADIUS = 2;
/** 날짜 글자(예: 11/28(토)) 하나가 겹치지 않게 차지할 폭(px) */
const LABEL_GAP = 72;
const one = (value: number) => (Math.round(value * 10) / 10).toLocaleString("ko-KR");

/**
 * 날마다의 값은 옅은 막대로, 흐름은 7일 평균 굵은 선으로 막대 위에 그린다.
 * 마우스를 올린 날의 막대를 진하게 하고 그날 값·평균을 띄운다. 같은 값은 이용 통계의 표로도 볼 수 있다
 */
export function TrendChart({ name, unit, points, height: H = DEFAULT_H }: Props) {
  const [active, setActive] = useState<number | null>(null);
  const [stage, W] = useWidth<HTMLDivElement>(FALLBACK_W);
  if (points.length === 0) return <p className={styles.empty}>아직 기록이 없어요.</p>;

  const ticks = axisTicks(Math.max(...points.map((point) => point.value)));
  const top = ticks[ticks.length - 1];
  const plotW = W - PAD.left - PAD.right;
  const plotH = H - PAD.top - PAD.bottom;
  const step = plotW / points.length;
  const x = (index: number) => PAD.left + step * (index + 0.5);
  const y = (value: number) => PAD.top + plotH - (value / top) * plotH;
  const last = points.length - 1;
  const barWidth = Math.min(28, Math.max(2, step * 0.62));
  const bottom = PAD.top + plotH;
  /** 바닥은 곧고 윗모서리만 둥근 막대 */
  const bar = (index: number, value: number) => {
    const left = x(index) - barWidth / 2;
    const topY = y(value);
    const r = Math.min(RADIUS, barWidth / 2, bottom - topY);
    return `M${left},${bottom} V${topY + r} Q${left},${topY} ${left + r},${topY} H${left + barWidth - r} Q${left + barWidth},${topY} ${left + barWidth},${topY + r} V${bottom} Z`;
  };
  const line = points.map((point, index) => `${index === 0 ? "M" : "L"}${x(index)},${y(point.average)}`).join(" ");
  // 오늘부터 7일 간격으로 날짜를 적는다. 2주 이하는 매일 적고, 칸이 좁아 글자가 겹치면 7일의 배수로 띄운다
  const every = points.length <= 14 ? 1 : 7 * Math.ceil(LABEL_GAP / (step * 7));
  const labels = points.map((_, index) => index).filter((index) => (last - index) % every === 0);

  function track(event: MouseEvent<SVGSVGElement>) {
    const box = event.currentTarget.getBoundingClientRect();
    const at = ((event.clientX - box.left) / box.width) * W;
    setActive(Math.min(last, Math.max(0, Math.floor((at - PAD.left) / step))));
  }

  return (
    <figure className={styles.figure}>
      <div className={styles.legend} aria-hidden="true">
        <span><i className={styles.barKey} />그날 값</span>
        <span><i className={styles.lineKey} />7일 평균</span>
      </div>
      <div className={styles.stage} ref={stage}>
        <svg viewBox={`0 0 ${W} ${H}`} className={styles.svg} role="img" onMouseMove={track} onMouseLeave={() => setActive(null)}
          aria-label={`${name}: ${formatDay(points[0].day)}부터 오늘까지. 오늘 ${formatCount(points[last].value)}${unit}, 7일 평균 ${one(points[last].average)}${unit}`}>
          {ticks.map((tick) => (
            <g key={tick} className={styles.grid}>
              <line x1={PAD.left} x2={PAD.left + plotW} y1={y(tick)} y2={y(tick)} />
              <text x={PAD.left - 10} y={y(tick)} textAnchor="end" dominantBaseline="middle">{formatCount(tick)}</text>
            </g>
          ))}
          {labels.map((index) => (
            <text key={index} x={x(index)} y={H - 10} textAnchor="middle" className={styles.day}>
              {index === last ? "오늘" : `${formatDay(points[index].day)}(${weekday(points[index].day)})`}
            </text>
          ))}
          
          {points.map((item, index) => item.value > 0 && (
            <path key={item.day} d={bar(index, item.value)} className={index === active || (active === null && index === last) ? styles.barOn : styles.bar} />
          ))}
          <path d={line} className={styles.line} />
        </svg>
        {active !== null && (
          <div className={styles.tip} style={{ left: `${(x(active) / W) * 100}%` }} data-edge={active > last - 5 ? "end" : active < 5 ? "start" : undefined}>
            <span className={styles.tipDay}>{active === last ? "오늘" : `${formatDay(points[active].day)} (${weekday(points[active].day)})`}</span>
            <span><b>{formatCount(points[active].value)}{unit}</b> 그날</span>
            <span className={styles.muted}>7일 평균 {one(points[active].average)}{unit}</span>
          </div>
        )}
      </div>
    </figure>
  );
}
