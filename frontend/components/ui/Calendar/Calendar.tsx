"use client";

import { useEffect, useRef, useState, type KeyboardEvent } from "react";
import { addDays, monthDays, shiftMonth } from "@/lib/calendar";
import { cn } from "@/lib/cn";
import { Icon } from "../Icon/Icon";
import styles from "./Calendar.module.css";

const WEEKDAYS = ["일", "월", "화", "수", "목", "금", "토"];
/** 달 단위에서 한 줄에 놓는 달 수 */
const MONTH_COLUMNS = 3;
/** 방향키로 옮기는 칸 수 */
const MOVES = { day: { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 }, month: { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -MONTH_COLUMNS, ArrowDown: MONTH_COLUMNS } } as Record<Unit, Record<string, number>>;

type Unit = "day" | "month";

type Props = {
  /** day는 날짜(YYYY-MM-DD)를, month는 달(YYYY-MM)을 고른다 */
  unit: Unit;
  label: string;
  /** 처음 보여 주고 초점을 둘 칸 */
  start: string;
  /** 이보다 앞 칸은 고를 수 없다 */
  min?: string;
  /** 고른 칸. 두 개면 사이도 옅게 칠한다(기간) */
  selected: (string | null)[];
  onPick: (key: string) => void;
  onEscape?: () => void;
  /** 처음 그릴 때 초점을 칸으로 옮긴다 */
  autoFocus?: boolean;
};

/** 한 달(또는 한 해)을 칸으로 보여 준다. 방향키로 칸을 옮기고 Enter로 고른다 */
export function Calendar({ unit, label, start, min, selected, onPick, onEscape, autoFocus = false }: Props) {
  const viewOf = (key: string) => key.slice(0, unit === "day" ? 7 : 4);
  const [focused, setFocused] = useState(start);
  const [view, setView] = useState(viewOf(start));
  const grid = useRef<HTMLDivElement>(null);
  /** 키보드로 옮겼거나 autoFocus면 초점 칸을 따라간다. 마우스로 달만 넘길 때는 초점을 뺏지 않는다 */
  const follow = useRef(autoFocus);

  useEffect(() => {
    if (follow.current) grid.current?.querySelector<HTMLButtonElement>(`[data-key="${focused}"]`)?.focus();
  }, [focused, view]);

  const cells = unit === "day" ? monthDays(view) : Array.from({ length: 12 }, (_, i) => `${view}-${String(i + 1).padStart(2, "0")}`);
  const disabled = (key: string) => min !== undefined && key < min.slice(0, key.length);
  const [from, to] = selected;
  const between = (key: string) => Boolean(from && to && from < key && key < to);
  const tabbable = cells.includes(focused) ? focused : cells.find((key) => key && !disabled(key));
  const shiftView = (by: number) => setView(unit === "day" ? shiftMonth(view, by) : String(Number(view) + by));

  function move(event: KeyboardEvent) {
    if (event.key === "Escape" && onEscape) {
      event.stopPropagation();
      return onEscape();
    }
    const by = MOVES[unit][event.key];
    if (by === undefined) return;
    event.preventDefault();
    const next = unit === "day" ? addDays(focused, by) : shiftMonth(focused, by);
    if (disabled(next)) return;
    follow.current = true;
    setFocused(next);
    setView(viewOf(next));
  }

  return (
    <div className={styles.calendar} role="group" aria-label={label} onKeyDown={move}>
      <div className={styles.head}>
        <button type="button" className={styles.nav} aria-label={unit === "day" ? "이전 달" : "이전 해"} disabled={min !== undefined && view <= min.slice(0, view.length)} onClick={() => shiftView(-1)}>
          <Icon name="back" size={18} />
        </button>
        <p className={styles.title} aria-live="polite">
          {Number(view.slice(0, 4))}년{unit === "day" && ` ${Number(view.slice(5))}월`}
        </p>
        <button type="button" className={styles.nav} aria-label={unit === "day" ? "다음 달" : "다음 해"} onClick={() => shiftView(1)}>
          <Icon name="arrow" size={18} />
        </button>
      </div>
      {unit === "day" && (
        <div className={styles.weekdays} aria-hidden="true">
          {WEEKDAYS.map((day, i) => (
            <span key={day} className={cn(i === 0 && styles.sunday)}>
              {day}
            </span>
          ))}
        </div>
      )}
      <div className={cn(styles.cells, unit === "month" && styles.months)} ref={grid}>
        {cells.map((key, i) =>
          key === null ? (
            <span key={`blank-${i}`} />
          ) : (
            <button
              key={key}
              type="button"
              data-key={key}
              className={cn(styles.cell, unit === "day" && i % 7 === 0 && styles.sunday, between(key) && styles.between, selected.includes(key) && styles.selected)}
              aria-label={cellLabel(key)}
              aria-pressed={selected.includes(key)}
              disabled={disabled(key)}
              tabIndex={key === tabbable ? 0 : -1}
              onFocus={() => setFocused(key)}
              onClick={() => onPick(key)}
            >
              {unit === "day" ? Number(key.slice(8)) : `${Number(key.slice(5))}월`}
            </button>
          ),
        )}
      </div>
    </div>
  );
}

/** 2026-12-10 → 2026년 12월 10일, 2026-12 → 2026년 12월 */
function cellLabel(key: string) {
  const [year, month, day] = key.split("-").map(Number);
  return `${year}년 ${month}월${day ? ` ${day}일` : ""}`;
}
