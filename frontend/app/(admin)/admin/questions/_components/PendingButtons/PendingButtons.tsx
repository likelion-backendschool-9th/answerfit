"use client";

import { useState, useTransition } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Modal } from "@/components/ui/Modal/Modal";
import { approveAction, rejectAction } from "@/features/admin/actions";
import { moderationReasonError, REASON_MAX } from "@/features/admin/rules";
import styles from "./PendingButtons.module.css";

/** revision: 조회한 버전. 작성자가 그 뒤에 고쳤으면 서버가 409로 알린다 */
export function PendingButtons({ id, revision }: { id: string; revision: string }) {
  const [rejecting, setRejecting] = useState(false);
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();

  function approve() {
    startTransition(async () => {
      const result = await approveAction(id, revision).catch(() => ({ error: "승인하지 못했어요. 다시 시도해 주세요." }));
      setError(result.error);
    });
  }

  return (
    <div className={styles.side}>
      <div className={styles.buttons}>
        <Button variant="outline" className={styles.reject} onClick={() => setRejecting(true)} disabled={pending}>
          반려
        </Button>
        <Button variant="accent" className={styles.approve} onClick={approve} disabled={pending}>
          {pending ? "승인 중" : "승인 · AI 답안 생성"}
        </Button>
      </div>
      {error && (
        <p className={styles.error} role="alert">
          {error}
        </p>
      )}
      <Modal open={rejecting} size="sm" title="질문 반려" description="작성자에게 반려 사유를 보여 줘요. 작성자는 고쳐서 다시 낼 수 있어요." onClose={() => setRejecting(false)}>
        {rejecting && <RejectForm id={id} revision={revision} onClose={() => setRejecting(false)} />}
      </Modal>
    </div>
  );
}

function RejectForm({ id, revision, onClose }: { id: string; revision: string; onClose: () => void }) {
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();

  function submit() {
    const problem = moderationReasonError(reason);
    setError(problem);
    if (problem) return;
    startTransition(async () => {
      // 실패하면 쓴 사유를 그대로 둔다
      const result = await rejectAction(id, revision, reason).catch(() => ({ error: "반려하지 못했어요. 다시 시도해 주세요." }));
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
        submit();
      }}
    >
      <label className={styles.label} htmlFor={`reject-${id}`}>
        반려 사유 <span className={styles.required}>*</span>
      </label>
      <textarea id={`reject-${id}`} className={styles.textarea} rows={4} maxLength={REASON_MAX} value={reason} aria-invalid={error ? true : undefined} onChange={(event) => setReason(event.target.value)} />
      {error && (
        <p className={styles.error} role="alert">
          {error}
        </p>
      )}
      <div className={styles.buttons}>
        <Button variant="outline" onClick={onClose} disabled={pending}>
          취소
        </Button>
        <Button variant="danger" type="submit" disabled={pending}>
          {pending ? "반려하는 중" : "반려하기"}
        </Button>
      </div>
    </form>
  );
}
