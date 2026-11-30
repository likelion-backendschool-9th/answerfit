"use client";

import { useState, useTransition } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Modal } from "@/components/ui/Modal/Modal";
import { removeExperienceAction } from "@/features/experience/actions";
import styles from "./RemoveDialog.module.css";

type Props = {
  /** 지울 경험. null이면 닫혀 있다 */
  id: string | null;
  /** 저장 전 임시 행이면 화면에서만 지운다 */
  draft?: boolean;
  onClose: () => void;
  onRemoved: (id: string) => void;
};

/** 지우면 되돌릴 수 없으니 한 번 더 묻는다 */
export function RemoveDialog({ id, draft = false, onClose, onRemoved }: Props) {
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();
  const close = () => {
    setError(undefined);
    onClose();
  };

  async function run() {
    if (!id) return;
    if (!draft) {
      const result = await removeExperienceAction(id).catch(() => ({ error: "삭제하지 못했어요. 다시 시도해 주세요." }));
      if (result.error) return setError(result.error);
    }
    onRemoved(id);
    close();
  }

  return (
    <Modal open={id !== null} title="경험을 삭제할까요?" description="역량별로 나눠 쓴 활동 내용과 성과까지 모두 삭제돼요. 되돌릴 수 없어요." size="sm" icon="trash" onClose={close}>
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
          삭제하기
        </Button>
      </div>
    </Modal>
  );
}
