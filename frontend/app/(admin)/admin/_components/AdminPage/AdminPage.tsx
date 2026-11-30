import type { ReactNode } from "react";
import { Suspense } from "react";
import { Notifications } from "@/app/_components/Notifications/Notifications";
import { dayLabel } from "@/features/admin/rules";
import styles from "./AdminPage.module.css";

type Props = { title: string; description: string; /** YYYY-MM-DD */ today: string; children: ReactNode };

export function AdminPage({ title, description, today, children }: Props) {
  return (
    <>
      <div className={styles.bar}>
        <p className={styles.crumb}>
          관리자 <span aria-hidden="true">›</span> {title}
        </p>
        <div className={styles.right}>
          <Suspense><Notifications /></Suspense>
          <time dateTime={today}>{dayLabel(today)}</time>
        </div>
      </div>
      <div className={styles.body}>
        <h1 className={styles.title}>{title}</h1>
        <p className={styles.description}>{description}</p>
        {children}
      </div>
    </>
  );
}
