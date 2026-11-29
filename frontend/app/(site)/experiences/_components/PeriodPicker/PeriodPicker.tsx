"use client";

import { useState } from "react";
import { Calendar } from "@/components/ui/Calendar/Calendar";
import { FilterChips } from "@/components/ui/FilterChips/FilterChips";
import { TextField } from "@/components/ui/TextField/TextField";
import { formatDate, periodError, readDate } from "@/features/experience/rules";
import type { Experience } from "@/features/experience/types";
import styles from "./PeriodPicker.module.css";

type Period = Pick<Experience, "startedOn" | "endedOn">;
type Unit = "day" | "month";

const FORMAT_ERROR = { day: "2025.03.04처럼 적어 주세요.", month: "2025.03처럼 적어 주세요." };

/**
 * 달력 하나로 기간을 고른다. 처음 누른 칸이 시작, 다음 누른 칸이 끝이다(거꾸로 누르면 바꿔 넣는다).
 * 칸에 직접 적어도 되고, 월까지만 고를 수도 있다. 끝을 비우면 진행 중이다.
 */
export function PeriodPicker({ value, onChange }: { value: Period; onChange: (value: Period) => void }) {
  const [unit, setUnit] = useState<Unit>(value.startedOn?.length === 7 ? "month" : "day");
  const [text, setText] = useState({ startedOn: show(value.startedOn), endedOn: show(value.endedOn) });
  /** 다음 달력 누르기가 끝을 정하는지. 열 때마다 시작부터 고른다 */
  const [pickingEnd, setPickingEnd] = useState(false);

  function emit(next: Period) {
    setText({ startedOn: show(next.startedOn), endedOn: show(next.endedOn) });
    onChange(next);
  }

  function pick(key: string) {
    const start = value.startedOn;
    setPickingEnd(!pickingEnd || !start);
    if (!pickingEnd || !start) return emit({ startedOn: key, endedOn: null });
    emit(key < start ? { startedOn: key, endedOn: start } : { startedOn: start, endedOn: key });
  }

  function type(field: keyof Period, raw: string) {
    setText({ ...text, [field]: raw });
    const date = raw.trim() ? readDate(raw) : null;
    if (!raw.trim() || date) onChange({ ...value, [field]: date });
  }

  function changeUnit(next: Unit) {
    setUnit(next);
    setPickingEnd(false);
    // 월로 바꾸면 고른 날의 일을 떼어 낸다. 일로 바꿀 때는 월 그대로 두고 달력에서 다시 고르게 한다
    if (next === "month") emit({ startedOn: value.startedOn?.slice(0, 7) ?? null, endedOn: value.endedOn?.slice(0, 7) ?? null });
  }

  const typeError = (field: keyof Period) => (text[field].trim() && !readDate(text[field]) ? FORMAT_ERROR[unit] : undefined);
  const placeholder = unit === "day" ? "2025.03.04" : "2025.03";

  return (
    <div className={styles.picker}>
      <FilterChips
        label="기간 단위"
        chips={[
          { label: "일까지", current: unit === "day", onSelect: () => changeUnit("day") },
          { label: "월까지", current: unit === "month", onSelect: () => changeUnit("month") },
        ]}
      />
      <div className={styles.fields}>
        <TextField label="시작" value={text.startedOn} placeholder={placeholder} inputMode="numeric" error={typeError("startedOn")} onChange={(event) => type("startedOn", event.target.value)} />
        <TextField
          label="종료"
          value={text.endedOn}
          placeholder="진행 중"
          inputMode="numeric"
          error={typeError("endedOn") ?? periodError(value.startedOn, value.endedOn) ?? undefined}
          onChange={(event) => type("endedOn", event.target.value)}
        />
      </div>
      <Calendar
        // 단위를 바꾸면 그 단위의 달력을 새로 그린다
        key={unit}
        unit={unit}
        label="기간 달력"
        start={value.startedOn ? keyOf(value.startedOn, unit) : today(unit)}
        selected={[value.startedOn, value.endedOn]}
        onPick={pick}
      />
      <p className={styles.hint}>{pickingEnd ? "끝나는 날을 눌러요. 진행 중이면 그대로 두면 돼요." : "시작하는 날을 누른 다음 끝나는 날을 눌러요."}</p>
    </div>
  );
}

const show = (date: string | null) => (date ? formatDate(date) : "");

/** 달력이 처음 보여 줄 칸. 일 단위인데 월까지만 있으면 그 달 1일이다 */
const keyOf = (date: string, unit: Unit) => (unit === "month" ? date.slice(0, 7) : date.length === 7 ? `${date}-01` : date);

/** 서버와 브라우저가 같은 날을 보도록 서울 기준으로 센다 */
const today = (unit: Unit) => new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Seoul" }).format(new Date()).slice(0, unit === "day" ? 10 : 7);
