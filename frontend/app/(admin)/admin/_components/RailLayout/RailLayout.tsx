import type { ReactNode } from "react";
import styles from "./RailLayout.module.css";

type Props = { children: ReactNode; rail: ReactNode; railLabel: string };

/** 넓은 칸과 오른쪽 레일을 6.5:3.5로 나눈다. 좁은 화면은 레일을 아래로 쌓는다 */
export function RailLayout({ children, rail, railLabel }: Props) {
  return (
    <div className={styles.layout}>
      <div className={styles.column}>{children}</div>
      <aside className={styles.column} aria-label={railLabel}>{rail}</aside>
    </div>
  );
}
