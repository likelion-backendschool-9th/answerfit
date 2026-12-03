"use client";

import { useState, useTransition } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Modal } from "@/components/ui/Modal/Modal";
import { TextField } from "@/components/ui/TextField/TextField";
import { changeInterviewLimitAction } from "@/features/admin/actions";
import { INTERVIEW_LIMIT_MAX, INTERVIEW_LIMIT_MIN, readInterviewLimit } from "@/features/admin/rules";
import type { AdminMember } from "@/features/admin/types";
import styles from "./LimitModal.module.css";

type Props = { member: AdminMember | null; onClose: () => void };

/** 회원의 계정당 면접 한도를 바꾼다. 비우면 기본값, 무제한 버튼은 횟수를 제한하지 않는다 */
export function LimitModal({ member, onClose }: Props) {
  return (
    <Modal open={member !== null} size="sm" title="면접 한도" onClose={onClose}>
      {member && <Form member={member} onClose={onClose} />}
    </Modal>
  );
}

function Form({ member: { id, nickname, interviewLimit, customInterviewLimit }, onClose }: { member: AdminMember; onClose: () => void }) {
  const [value, setValue] = useState(customInterviewLimit && interviewLimit !== null ? String(interviewLimit) : "");
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();

  function save(raw: string, unlimited = false) {
    if (!unlimited) {
      const read = readInterviewLimit(raw);
      if ("error" in read) return setError(read.error);
    }
    startTransition(async () => {
      const result = await changeInterviewLimitAction(id, raw, unlimited).catch(() => ({ error: "한도를 바꾸지 못했어요. 다시 시도해 주세요." }));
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
        {interviewLimit === null
          ? `${nickname}님은 지금 면접 횟수 제한이 없어요.`
          : `${nickname}님은 지금 계정당 ${interviewLimit}회${customInterviewLimit ? "로 따로 정해져 있어요." : "(기본값)예요."}`}
      </p>
      <TextField
        label="계정당 면접 한도"
        inputMode="numeric"
        placeholder="비우면 기본값"
        value={value}
        error={error}
        hint={`${INTERVIEW_LIMIT_MIN}~${INTERVIEW_LIMIT_MAX}회. 0회면 면접을 볼 수 없어요. 비우면 기본값으로 돌아가요.`}
        onChange={(event) => {
          setValue(event.target.value);
          setError(undefined);
        }}
      />
      <div className={styles.buttons}>
        <Button variant="outline" onClick={onClose} disabled={pending}>
          취소
        </Button>
        <Button variant="outline" onClick={() => save(value, true)} disabled={pending || interviewLimit === null}>
          무제한
        </Button>
        <Button type="submit" disabled={pending}>
          {pending ? "저장 중" : "저장"}
        </Button>
      </div>
    </form>
  );
}
