"use client";

import { useState, type KeyboardEvent } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { TextField } from "@/components/ui/TextField/TextField";
import { CORE_VALUE_COUNT, CORE_VALUE_MAX } from "@/features/interview/setup";
import styles from "./CoreValueField.module.css";

type Props = { values: string[]; onChange: (values: string[]) => void };

/** 인성 면접에서 회사 핵심가치를 직접 입력한다. 비워 두면 가치 질문 없이 진행한다 */
export function CoreValueField({ values, onChange }: Props) {
  const [value, setValue] = useState("");
  const full = values.length >= CORE_VALUE_COUNT;

  function add() {
    const next = value.trim();
    if (next && !values.includes(next) && !full) onChange([...values, next]);
    setValue("");
  }

  function onKeyDown(event: KeyboardEvent) {
    // 한글을 조합하는 중의 Enter는 글자를 정하는 키다
    if (event.nativeEvent.isComposing || event.key !== "Enter") return;
    event.preventDefault();
    add();
  }

  return (
    <div className={styles.root}>
      <div className={styles.row}>
        <TextField
          label="핵심가치"
          hint={full ? `${CORE_VALUE_COUNT}개까지 입력할 수 있어요.` : `Enter로 추가해요. ${CORE_VALUE_COUNT}개까지, 각 ${CORE_VALUE_MAX}자 이내예요.`}
          placeholder="예: 고객 중심"
          maxLength={CORE_VALUE_MAX}
          disabled={full}
          value={value}
          onChange={(event) => setValue(event.target.value)}
          onKeyDown={onKeyDown}
        />
        <Button variant="outline" className={styles.add} disabled={full || !value.trim()} onClick={add}>
          추가
        </Button>
      </div>
      {values.length > 0 && (
        <ul className={styles.values} aria-label="입력한 핵심가치">
          {values.map((one) => (
            <li key={one} className={styles.value}>
              {one}
              <button type="button" className={styles.remove} aria-label={`${one} 빼기`} onClick={() => onChange(values.filter((other) => other !== one))}>
                <Icon name="close" size={14} />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
