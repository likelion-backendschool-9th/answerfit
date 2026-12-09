"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button/Button";
import { TextField } from "@/components/ui/TextField/TextField";
import { grantAdminAction, revokeAdminAction, sendAdminMessageAction } from "@/features/admin/actions";
import { MESSAGE_MAX } from "@/features/admin/rules";
import type { AdminAccount } from "@/features/admin/types";
import { ConfirmDialog } from "../../../_components/ConfirmDialog/ConfirmDialog";
import styles from "./AdminAccounts.module.css";

/** 지정은 이메일로, 해제와 메시지는 줄마다. 모두 창을 거친다. 목록은 서버 액션이 끝나면 다시 그려진다 */
export function AdminAccounts({ items }: { items: AdminAccount[] }) {
  const [email, setEmail] = useState("");
  const [error, setError] = useState<string>();
  const [granting, setGranting] = useState(false);
  const [target, setTarget] = useState<AdminAccount | null>(null);
  const [recipient, setRecipient] = useState<AdminAccount | null>(null);
  const [message, setMessage] = useState("");

  return (
    <>
      <form
        className={styles.grant}
        onSubmit={(event) => {
          event.preventDefault();
          if (!email.trim()) return setError("관리자로 지정할 회원의 이메일을 써 주세요.");
          setError(undefined);
          setGranting(true);
        }}
      >
        <div className={styles.field}>
          <TextField
            label="회원 이메일"
            type="email"
            autoComplete="off"
            placeholder="name@example.com"
            value={email}
            error={error}
            hint="가입한 회원만 지정할 수 있어요. 이용 정지된 회원은 지정할 수 없어요."
            onChange={(event) => setEmail(event.target.value)}
          />
        </div>
        <Button type="submit" size="lg" className={styles.submit}>
          관리자로 지정
        </Button>
      </form>

      <div className={styles.scroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              <th>관리자</th>
              <th className={styles.date}>지정일</th>
              <th className={styles.by}>지정한 관리자</th>
              <th className={styles.tools}>
                <span className={styles.hidden}>관리</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {items.map((admin) => (
              <tr key={admin.id}>
                <td>
                  <p>{admin.nickname}</p>
                  <p className={styles.muted}>{admin.email}</p>
                </td>
                <td className={styles.muted}>{admin.grantedOn?.replaceAll("-", ".") ?? "기록 없음"}</td>
                <td className={styles.muted}>{admin.grantedBy ?? "—"}</td>
                <td className={styles.action}>
                  {admin.self ? (
                    <span className={styles.me}>나</span>
                  ) : (
                    <div className={styles.buttons}>
                      <button type="button" className={styles.message} aria-label={`${admin.nickname}님에게 메시지`} onClick={() => setRecipient(admin)}>
                        메시지
                      </button>
                      <button type="button" className={styles.revoke} aria-label={`${admin.nickname} 관리자 해제`} onClick={() => setTarget(admin)}>
                        해제
                      </button>
                    </div>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <ConfirmDialog
        open={granting}
        title="관리자로 지정할까요?"
        description={`${email.trim()} 회원이 모든 관리자 화면을 쓸 수 있게 돼요.`}
        action="지정"
        run={() => grantAdminAction(email)}
        onClose={() => setGranting(false)}
        onDone={() => setEmail("")}
      />
      <ConfirmDialog
        open={target !== null}
        title="관리자에서 해제할까요?"
        description={`${target?.nickname ?? ""}님은 바로 관리자 화면을 쓸 수 없게 돼요.`}
        action="해제"
        run={() => (target ? revokeAdminAction(target.id) : Promise.resolve({}))}
        onClose={() => setTarget(null)}
      />
      <ConfirmDialog
        open={recipient !== null}
        title={`${recipient?.nickname ?? ""}님에게 메시지 보내기`}
        description="받는 관리자의 알림함에 보낸 사람 이름과 함께 한 줄로 들어가요."
        action="보내기"
        tone="primary"
        run={() => (recipient ? sendAdminMessageAction(recipient.id, message) : Promise.resolve({}))}
        onClose={() => setRecipient(null)}
        onDone={() => setMessage("")}
      >
        <TextField
          label="메시지"
          autoComplete="off"
          maxLength={MESSAGE_MAX}
          value={message}
          hint={`${message.trim().length}/${MESSAGE_MAX}자`}
          onChange={(event) => setMessage(event.target.value)}
        />
      </ConfirmDialog>
    </>
  );
}
