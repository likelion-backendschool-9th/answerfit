import Link from "next/link";
import { Icon, type IconName } from "@/components/ui/Icon/Icon";
import { cn } from "@/lib/cn";
import styles from "./TodoList.module.css";

/** count가 null이면 그 조회가 실패한 것이다. tone은 쌓여 있을 때의 상태색이다 */
export type Todo = { label: string; icon: IconName; href: string; count: number | null; tone: "warning" | "danger" };

/** 처리할 일을 줄마다 건수와 함께 보인다. 쌓인 줄만 상태색을 입히고, 0건은 "없음"으로 흐리게 둔다 */
export function TodoList({ items }: { items: Todo[] }) {
  return (
    <ul className={styles.list}>
      {items.map(({ label, icon, href, count, tone }) => {
        const waiting = count !== null && count > 0;
        return (
          <li key={label}>
            <Link href={href} className={cn(styles.row, waiting && styles[tone])}>
              <span className={styles.icon} aria-hidden="true">
                <Icon name={icon} size={14} />
              </span>
              <span className={styles.label}>{label}</span>
              <span className={styles.count}>{count === null ? "불러오지 못함" : waiting ? `${count.toLocaleString("ko-KR")}건` : "없음"}</span>
              <Icon name="chevron" size={12} />
            </Link>
          </li>
        );
      })}
    </ul>
  );
}
