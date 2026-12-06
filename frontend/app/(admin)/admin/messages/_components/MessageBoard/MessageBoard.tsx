"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button/Button";
import { TextField } from "@/components/ui/TextField/TextField";
import { sendMessageAction } from "@/features/admin/actions";
import { errorLogTime, MESSAGE_MAX, messageError } from "@/features/admin/rules";
import type { AdminMessage } from "@/features/admin/types";
import { ConfirmDialog } from "../../../_components/ConfirmDialog/ConfirmDialog";
import styles from "./MessageBoard.module.css";

/** 쓰고, 한 번 더 묻고, 보낸다. 목록은 서버 액션이 끝나면 다시 그려진다 */
export function MessageBoard({ items }: { items: AdminMessage[] }) {
  const [content, setContent] = useState("");
  const [error, setError] = useState<string>();
  const [confirming, setConfirming] = useState(false);

  return (
    <>
      <form
        className={styles.compose}
        onSubmit={(event) => {
          event.preventDefault();
          const invalid = messageError(content);
          setError(invalid);
          if (!invalid) setConfirming(true);
        }}
      >
        <div className={styles.field}>
          <TextField
            label="메시지"
            autoComplete="off"
            maxLength={MESSAGE_MAX}
            placeholder="예: 12월 10일 새벽 2시부터 30분 동안 서비스를 점검해요."
            value={content}
            error={error}
            hint={`알림에 한 줄로 보여요. ${content.trim().length}/${MESSAGE_MAX}자`}
            onChange={(event) => setContent(event.target.value)}
          />
        </div>
        <Button type="submit" size="lg" className={styles.submit}>
          회원 전체에게 보내기
        </Button>
      </form>

      <h2 className={styles.heading}>최근 보낸 메시지</h2>
      {items.length === 0 ? (
        <p className={styles.empty}>아직 보낸 메시지가 없어요.</p>
      ) : (
        <div className={styles.scroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th className={styles.time}>보낸 시각</th>
                <th className={styles.sender}>보낸 관리자</th>
                <th>내용</th>
              </tr>
            </thead>
            <tbody>
              {items.map((message) => (
                <tr key={message.id}>
                  <td className={styles.muted}>
                    <time dateTime={message.sentAt}>{errorLogTime(message.sentAt)}</time>
                  </td>
                  <td className={styles.muted}>{message.sender ?? "탈퇴한 관리자"}</td>
                  <td>{message.content}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <ConfirmDialog
        open={confirming}
        title="회원 전체에게 보낼까요?"
        description={`“${content.trim()}” 메시지가 모든 회원의 알림함에 들어가요. 보낸 뒤에는 되돌릴 수 없어요.`}
        action="보내기"
        tone="primary"
        run={() => sendMessageAction(content)}
        onClose={() => setConfirming(false)}
        onDone={() => setContent("")}
      />
    </>
  );
}
