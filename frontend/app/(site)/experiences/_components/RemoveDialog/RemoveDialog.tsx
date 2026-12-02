"use client";

import { useState, useTransition } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Modal } from "@/components/ui/Modal/Modal";
import { removeExperiences } from "@/features/experience/saver";
import styles from "./RemoveDialog.module.css";

type Props = {
  /** 지울 경험. 비어 있으면 닫혀 있다 */
  ids: readonly string[];
  onClose: () => void;
  onRemoved: (ids: string[]) => void;
};

/** 지우면 되돌릴 수 없으니 한 번 더 묻는다 */
export function RemoveDialog({ ids, onClose, onRemoved }: Props) {
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();
  const close = () => {
    if (pending) return;
    setError(undefined);
    onClose();
  };

  async function run() {
    setError(undefined);
    const { removed, errors } = await removeExperiences(ids);
    if (removed.length > 0) onRemoved(removed);
    if (errors.length > 0) {
      const progress = removed.length > 0 ? `${removed.length}개를 삭제했어요. ` : "";
      setError(ids.length === 1 ? errors[0] : `${progress}${errors.length}개를 삭제하지 못했어요. 다시 시도해 주세요.`);
      return;
    }
    onClose();
  }

  const title = ids.length > 1 ? `경험 ${ids.length}개를 삭제할까요?` : "경험을 삭제할까요?";
  return (
    <Modal open={ids.length > 0} title={title} description="역량별로 나눠 쓴 활동 내용과 성과까지 모두 삭제돼요. 되돌릴 수 없어요." size="sm" icon="trash" onClose={close}>
      {error && (
        <p className={styles.error} role="alert">
          {error}
        </p>
      )}
      <div className={styles.buttons}>
        <Button variant="outline" className={styles.button} onClick={close} disabled={pending}>
          취소
        </Button>
        <Button variant="danger" className={styles.button} disabled={pending} onClick={() => startTransition(run)}>
          {pending ? "삭제 중…" : error ? "다시 시도" : "삭제하기"}
        </Button>
      </div>
    </Modal>
  );
}
