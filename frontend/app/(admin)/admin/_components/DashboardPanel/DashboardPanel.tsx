import Link from "next/link";
import type { ReactNode } from "react";
import { Icon, type IconName } from "@/components/ui/Icon/Icon";
import styles from "./DashboardPanel.module.css";

type Props = { title: string; icon: IconName; /** 자세한 화면. 없으면 링크를 두지 않는다 */ href?: string; more?: string; children: ReactNode };

/** 그래프나 표 하나를 담는 칸. 오른쪽 위 링크로 자세한 화면에 간다 */
export function DashboardPanel({ title, icon, href, more, children }: Props) {
  return (
    <section className={styles.panel} aria-label={title}>
      <header className={styles.head}>
        <h2 className={styles.title}>
          <Icon name={icon} size={16} />
          {title}
        </h2>
        {href && (
          <Link href={href} className={styles.more}>
            {more}
            <Icon name="chevron" size={12} />
          </Link>
        )}
      </header>
      {children}
    </section>
  );
}

/** 조회가 실패했을 때 칸 안에 보인다 */
export function PanelFailed() {
  return <p className={styles.failed}>불러오지 못했어요. 잠시 뒤 다시 열어 주세요.</p>;
}
