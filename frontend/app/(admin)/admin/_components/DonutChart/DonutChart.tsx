import { donutSlices } from "@/features/admin/dashboard";
import { formatCount } from "@/features/aitoken/rules";
import { cn } from "@/lib/cn";
import styles from "./DonutChart.module.css";

type Slice = { label: string; value: number };
type Props = { name: string; unit: string; slices: Slice[]; center: { value: string; label: string } };

/** 조각 사이는 바탕색 틈으로 뗀다. 색만으로 가리지 않게 범례에 이름·수·비율을 함께 적는다 */
export function DonutChart({ name, unit, slices, center }: Props) {
  const parts = donutSlices(slices.map((slice) => slice.value));
  const total = slices.reduce((sum, slice) => sum + slice.value, 0);
  const visible = parts.filter((part) => part.size > 0).length;
  const percent = (size: number) => `${Math.round(size * 100)}%`;
  return (
    <figure className={styles.figure}>
      <svg viewBox="0 0 100 100" className={styles.ring} role="img"
        aria-label={`${name}: ${slices.map((slice, index) => `${slice.label} ${formatCount(slice.value)}${unit}(${percent(parts[index].size)})`).join(", ")}`}>
        <circle cx="50" cy="50" r="40" pathLength={100} className={styles.track} />
        {parts.map((part, index) => part.size > 0 && (
          <circle key={slices[index].label} cx="50" cy="50" r="40" pathLength={100}
            className={cn(styles.slice, styles[`series${index + 1}`])}
            strokeDasharray={`${Math.max(part.size * 100 - (visible > 1 ? 1 : 0), 0)} 100`} strokeDashoffset={-part.start * 100}>
            <title>{`${slices[index].label} · ${formatCount(slices[index].value)}${unit} (${percent(part.size)})`}</title>
          </circle>
        ))}
        <text x="50" y="50" textAnchor="middle" className={styles.centerValue}>{center.value}</text>
        <text x="50" y="68" textAnchor="middle" className={styles.centerLabel}>{center.label}</text>
      </svg>
      <ul className={styles.legend}>
        {slices.map((slice, index) => (
          <li key={slice.label}>
            <span className={cn(styles.swatch, styles[`series${index + 1}`])} aria-hidden="true" />
            <span>{slice.label}</span>
            <span className={styles.count}>
              {formatCount(slice.value)}{unit}
              <span className={styles.muted}> · {total === 0 ? "—" : percent(parts[index].size)}</span>
            </span>
          </li>
        ))}
      </ul>
    </figure>
  );
}

type GaugeProps = { name: string; /** 0 이상. 1이 100% */ ratio: number | null; value: string; label: string; tone?: "warning" | "danger" };

/** 예산처럼 한도가 있는 값. 100%를 넘으면 고리를 다 채운다 */
export function Gauge({ name, ratio, value, label, tone }: GaugeProps) {
  const filled = ratio === null ? 0 : Math.min(ratio, 1) * 100;
  return (
    <svg viewBox="0 0 100 100" className={cn(styles.ring, tone && styles[tone])} role="img" aria-label={`${name}: ${value} ${label}`}>
      <circle cx="50" cy="50" r="40" pathLength={100} className={styles.track} />
      {filled > 0 && <circle cx="50" cy="50" r="40" pathLength={100} className={styles.meter} strokeDasharray={`${filled} 100`} />}
      <text x="50" y="50" textAnchor="middle" className={styles.centerValue}>{value}</text>
      <text x="50" y="68" textAnchor="middle" className={styles.centerLabel}>{label}</text>
    </svg>
  );
}
