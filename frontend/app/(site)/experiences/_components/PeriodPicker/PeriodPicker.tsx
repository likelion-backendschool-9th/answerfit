"use client";

import { useState } from "react";
import { Calendar } from "@/components/ui/Calendar/Calendar";
import { TextField } from "@/components/ui/TextField/TextField";
import { formatDate, periodError, readDate } from "@/features/experience/rules";
import type { Experience } from "@/features/experience/types";
import styles from "./PeriodPicker.module.css";

type Period = Pick<Experience, "startedOn" | "endedOn">;

const FORMAT_ERROR = "2025.03.04처럼 적어 주세요.";

/**
 * 달력 하나로 기간을 고른다. 처음 누른 칸이 시작, 다음 누른 칸이 끝이다(거꾸로 누르면 바꿔 넣는다).
 * 칸에 직접 적어도 된다. 끝을 비우면 진행 중이다. 백엔드가 날짜로 저장해 일까지 고른다.
 */
export function PeriodPicker({ value, onChange }: { value: Period; onChange: (value: Period) => void }) {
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

  const typeError = (field: keyof Period) => (text[field].trim() && !readDate(text[field]) ? FORMAT_ERROR : undefined);

  return (
    <div className={styles.picker}>
      <div className={styles.fields}>
        <TextField label="시작" value={text.startedOn} placeholder="2025.03.04" inputMode="numeric" error={typeError("startedOn")} onChange={(event) => type("startedOn", event.target.value)} />
        <TextField
          label="종료"
          value={text.endedOn}
          placeholder="진행 중"
          inputMode="numeric"
          error={typeError("endedOn") ?? periodError(value.startedOn, value.endedOn) ?? undefined}
          onChange={(event) => type("endedOn", event.target.value)}
        />
      </div>
      <div className={styles.calendar}>
        <Calendar label="기간 달력" start={value.startedOn ?? today()} selected={[value.startedOn, value.endedOn]} onPick={pick} />
      </div>
      <p className={styles.hint}>{pickingEnd ? "끝나는 날을 눌러요. 진행 중이면 그대로 두면 돼요." : "시작하는 날을 누른 다음 끝나는 날을 눌러요."}</p>
    </div>
  );
}

const show = (date: string | null) => (date ? formatDate(date) : "");

/** 서버와 브라우저가 같은 날을 보도록 서울 기준으로 센다 */
const today = () => new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Seoul" }).format(new Date());
