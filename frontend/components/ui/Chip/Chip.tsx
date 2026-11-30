import type { ReactNode } from "react";
import { cn } from "@/lib/cn";
import styles from "./Chip.module.css";

type Props = {
  tone?: "light" | "dark";
  /** sm은 표 셀처럼 줄 높이가 낮은 곳에 쓴다 */
  size?: "md" | "sm";
  /** 점선 테두리. 기본 제공 값과 회원이 직접 만든 값을 구분할 때 쓴다 */
  dashed?: boolean;
  children: ReactNode;
};

export function Chip({ tone = "light", size = "md", dashed = false, children }: Props) {
  return <span className={cn(styles.chip, styles[tone], size === "sm" && styles.sm, dashed && styles.dashed)}>{children}</span>;
}
