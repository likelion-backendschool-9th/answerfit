"use client";

import { useState, useTransition } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Modal } from "@/components/ui/Modal/Modal";
import { TextField } from "@/components/ui/TextField/TextField";
import { changeDailyLimitAction } from "@/features/admin/actions";
import { DAILY_LIMIT_MAX, DAILY_LIMIT_MIN, readDailyLimit } from "@/features/admin/rules";
import type { AdminMember } from "@/features/admin/types";
import styles from "./LimitModal.module.css";

type Props = { member: AdminMember | null; onClose: () => void };

/** 회원의 하루 면접 한도를 바꾼다. 비우면 기본값으로 돌아간다 */
export function LimitModal({ member, onClose }: Props) {
  return (
    <Modal open={member !== null} size="sm" title="하루 면접 한도" onClose={onClose}>
      {member && <Form member={member} onClose={onClose} />}
    </Modal>
  );
}

function Form({ member: { id, nickname, dailyLimit, customDailyLimit }, onClose }: { member: AdminMember; onClose: () => void }) {
  const [value, setValue] = useState(customDailyLimit ? String(dailyLimit) : "");
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();

  function save(raw: string) {
    const read = readDailyLimit(raw);
    if ("error" in read) return setError(read.error);
    startTransition(async () => {
      const result = await changeDailyLimitAction(id, raw).catch(() => ({ error: "한도를 바꾸지 못했어요. 다시 시도해 주세요." }));
      if (result.error) setError(result.error);
      else onClose();
    });
  }

  return (
    <form
      noValidate
      className={styles.form}
      onSubmit={(event) => {
        event.preventDefault();
        save(value);
      }}
    >
      <p className={styles.info}>
        {nickname}님은 지금 하루 {dailyLimit}회{customDailyLimit ? "로 따로 정해져 있어요." : "(기본값)예요."}
      </p>
      <TextField
        label="하루 면접 한도"
        inputMode="numeric"
        placeholder="비우면 기본값"
        value={value}
        error={error}
        hint={`${DAILY_LIMIT_MIN}~${DAILY_LIMIT_MAX}회. 0회면 면접을 볼 수 없어요. 비우면 기본값으로 돌아가요.`}
        onChange={(event) => {
          setValue(event.target.value);
          setError(undefined);
        }}
      />
      <div className={styles.buttons}>
        <Button variant="outline" onClick={onClose} disabled={pending}>
          취소
        </Button>
        <Button type="submit" disabled={pending}>
          {pending ? "저장 중" : "저장"}
        </Button>
      </div>
    </form>
  );
}
