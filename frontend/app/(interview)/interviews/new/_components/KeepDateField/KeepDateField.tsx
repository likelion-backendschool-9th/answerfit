"use client";

import { useEffect, useRef, useState } from "react";
import { Calendar } from "@/components/ui/Calendar/Calendar";
import { Icon } from "@/components/ui/Icon/Icon";
import { daysUntil } from "@/features/interview/result";
import { KEEP_DAYS, lastKeepDate, longDateLabel } from "@/features/interview/setup";
import { cn } from "@/lib/cn";
import styles from "./KeepDateField.module.css";

type Props = { value: string | null; today: string; onChange: (value: string | null) => void };

/** 날짜는 "2026년 12월 10일 (목) D-15"로 보이고, 누르면 아래에 달력이 열린다. 오늘 전 날짜와 최대 보관일 뒤는 고를 수 없다 */
export function KeepDateField({ value, today, onChange }: Props) {
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const days = value ? daysUntil(value, today) : null;

  useEffect(() => {
    if (!open) return;
    const closeOutside = (event: PointerEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("pointerdown", closeOutside);
    return () => document.removeEventListener("pointerdown", closeOutside);
  }, [open]);

  function close() {
    setOpen(false);
    trigger.current?.focus();
  }

  function pick(date: string) {
    onChange(date);
    close();
  }

  return (
    <div className={styles.root} ref={root}>
      <button type="button" ref={trigger} className={styles.field} aria-haspopup="dialog" aria-expanded={open} onClick={() => setOpen(!open)}>
        <Icon name="calendar" size={20} />
        <span className={value ? styles.value : styles.placeholder}>{value ? longDateLabel(value) : `고르지 않으면 면접일부터 ${KEEP_DAYS}일 뒤 삭제돼요`}</span>
        {days !== null && days >= 0 && <span className={styles.dday}>{days === 0 ? "D-DAY" : `D-${days}`}</span>}
        <span className={cn(styles.chevron, open && styles.up)}>
          <Icon name="down" size={20} />
        </span>
        <span className={styles.hidden}>영상 보관 기간 고르기</span>
      </button>
      {open && (
        // 열 때마다 새로 그려 고른 날(없으면 오늘)의 달에서 시작한다
        <div className={styles.popover} role="dialog" aria-modal="false" aria-label="영상 보관 기간 달력">
          <Calendar label="영상 보관 기간" start={value ?? today} min={today} max={lastKeepDate(today)} selected={[value]} onPick={pick} onEscape={close} autoFocus />
        </div>
      )}
    </div>
  );
}
