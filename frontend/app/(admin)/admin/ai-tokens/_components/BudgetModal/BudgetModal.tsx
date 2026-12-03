"use client";

import { useState, useTransition } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Modal } from "@/components/ui/Modal/Modal";
import { TextField } from "@/components/ui/TextField/TextField";
import { changeBudgetAction } from "@/features/aitoken/actions";
import { readBudget } from "@/features/aitoken/rules";
import type { ProviderTokens } from "@/features/aitoken/types";
import styles from "./BudgetModal.module.css";

type Props = { provider: ProviderTokens | null; onClose: () => void };

/** 제공자의 월 예산(USD)을 바꾼다. 비우면 예산을 지운다 */
export function BudgetModal({ provider, onClose }: Props) {
  return (
    <Modal open={provider !== null} size="sm" title={`${provider?.label ?? ""} 월 예산`} onClose={onClose}>
      {provider && <Form provider={provider} onClose={onClose} />}
    </Modal>
  );
}

function Form({ provider: { provider, budgetUsd }, onClose }: { provider: ProviderTokens; onClose: () => void }) {
  const [value, setValue] = useState(budgetUsd === null ? "" : String(budgetUsd));
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();

  function save() {
    const read = readBudget(value);
    if ("error" in read) return setError(read.error);
    startTransition(async () => {
      const result = await changeBudgetAction(provider, value).catch(() => ({ error: "예산을 바꾸지 못했어요. 다시 시도해 주세요." }));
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
        save();
      }}
    >
      <TextField
        label="월 예산 (USD)"
        inputMode="decimal"
        placeholder="예: 100"
        value={value}
        error={error}
        hint="제공자 콘솔에 정한 월 한도나 충전한 금액을 넣어요. 비우면 예산을 지워요."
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
