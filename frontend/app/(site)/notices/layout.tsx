import type { ReactNode } from "react";
import { Suspense } from "react";
import { TopBar } from "@/app/_components/TopBar/TopBar";
import { PATHS } from "@/app/_lib/paths";
import styles from "../archive/page.module.css";

export const metadata = { title: "공지사항" };

export default function NoticeLayout({ children }: { children: ReactNode }) {
  return (
    <>
      <TopBar current={PATHS.notices} />
      <div className={styles.content}>
        <Suspense>{children}</Suspense>
      </div>
    </>
  );
}
