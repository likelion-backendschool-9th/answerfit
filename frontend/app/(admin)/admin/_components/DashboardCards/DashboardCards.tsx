import Link from "next/link";
import type { DashboardFigure } from "@/features/admin/dashboard";
import { cn } from "@/lib/cn";
import styles from "./DashboardCards.module.css";

/** figure가 null이면 그 조회가 실패한 것이다 */
export type DashboardCard = { label: string; href: string; figure: DashboardFigure | null };

export function DashboardCards({ cards }: { cards: DashboardCard[] }) {
  return (
    <ul className={styles.cards}>
      {cards.map(({ label, href, figure }) => (
        <li key={label}>
          <Link href={href} className={styles.card}>
            <span className={styles.label}>{label}</span>
            {figure ? (
              <span className={styles.body}>
                <span className={cn(styles.value, figure.tone && styles[figure.tone])}>{figure.value}</span>
                <span className={styles.note}>{figure.note}</span>
              </span>
            ) : (
              <span className={styles.note}>불러오지 못했어요</span>
            )}
          </Link>
        </li>
      ))}
    </ul>
  );
}
