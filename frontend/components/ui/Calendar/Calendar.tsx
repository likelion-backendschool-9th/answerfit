"use client";

import { useEffect, useRef, useState, type KeyboardEvent } from "react";
import { addDays, monthDays, shiftMonth } from "@/lib/calendar";
import { cn } from "@/lib/cn";
import { Icon } from "../Icon/Icon";
import styles from "./Calendar.module.css";

const WEEKDAYS = ["일", "월", "화", "수", "목", "금", "토"];
/** 방향키로 옮기는 날 수 */
const MOVES: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 };

type Props = {
  label: string;
  /** 처음 보여 주고 초점을 둘 날(YYYY-MM-DD) */
  start: string;
  /** 이보다 앞 날은 고를 수 없다 */
  min?: string;
  /** 이보다 뒤 날은 고를 수 없다 */
  max?: string;
  /** 고른 날. 두 개면 사이도 옅게 칠한다(기간) */
  selected: (string | null)[];
  onPick: (date: string) => void;
  onEscape?: () => void;
  /** 처음 그릴 때 초점을 칸으로 옮긴다 */
  autoFocus?: boolean;
};

/** 한 달을 칸으로 보여 준다. 방향키로 칸을 옮기고 Enter로 고른다 */
export function Calendar({ label, start, min, max, selected, onPick, onEscape, autoFocus = false }: Props) {
  const [focused, setFocused] = useState(start);
  const [view, setView] = useState(start.slice(0, 7));
  const grid = useRef<HTMLDivElement>(null);
  /** 키보드로 옮겼거나 autoFocus면 초점 칸을 따라간다. 마우스로 달만 넘길 때는 초점을 뺏지 않는다 */
  const follow = useRef(autoFocus);

  useEffect(() => {
    if (follow.current) grid.current?.querySelector<HTMLButtonElement>(`[data-key="${focused}"]`)?.focus();
  }, [focused, view]);

  const cells = monthDays(view);
  const disabled = (key: string) => (min !== undefined && key < min) || (max !== undefined && key > max);
  const [from, to] = selected;
  const between = (key: string) => Boolean(from && to && from < key && key < to);
  const tabbable = cells.includes(focused) ? focused : cells.find((key) => key && !disabled(key));

  function move(event: KeyboardEvent) {
    if (event.key === "Escape" && onEscape) {
      event.stopPropagation();
      return onEscape();
    }
    const by = MOVES[event.key];
    if (by === undefined) return;
    event.preventDefault();
    const next = addDays(focused, by);
    if (disabled(next)) return;
    follow.current = true;
    setFocused(next);
    setView(next.slice(0, 7));
  }

  return (
    <div className={styles.calendar} role="group" aria-label={label} onKeyDown={move}>
      <div className={styles.head}>
        <button type="button" className={styles.nav} aria-label="이전 달" disabled={min !== undefined && view <= min.slice(0, 7)} onClick={() => setView(shiftMonth(view, -1))}>
          <Icon name="back" size={18} />
        </button>
        <p className={styles.title} aria-live="polite">
          {Number(view.slice(0, 4))}년 {Number(view.slice(5))}월
        </p>
        <button type="button" className={styles.nav} aria-label="다음 달" disabled={max !== undefined && view >= max.slice(0, 7)} onClick={() => setView(shiftMonth(view, 1))}>
          <Icon name="arrow" size={18} />
        </button>
      </div>
      <div className={styles.weekdays} aria-hidden="true">
        {WEEKDAYS.map((day, i) => (
          <span key={day} className={cn(i === 0 && styles.sunday)}>
            {day}
          </span>
        ))}
      </div>
      <div className={styles.cells} ref={grid}>
        {cells.map((key, i) =>
          key === null ? (
            <span key={`blank-${i}`} />
          ) : (
            <button
              key={key}
              type="button"
              data-key={key}
              className={cn(styles.cell, i % 7 === 0 && styles.sunday, between(key) && styles.between, selected.includes(key) && styles.selected)}
              aria-label={cellLabel(key)}
              aria-pressed={selected.includes(key)}
              disabled={disabled(key)}
              tabIndex={key === tabbable ? 0 : -1}
              onFocus={() => setFocused(key)}
              onClick={() => onPick(key)}
            >
              {Number(key.slice(8))}
            </button>
          ),
        )}
      </div>
    </div>
  );
}

/** 2026-12-10 → 2026년 12월 10일 */
function cellLabel(key: string) {
  const [year, month, day] = key.split("-").map(Number);
  return `${year}년 ${month}월 ${day}일`;
}
