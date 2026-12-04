import { AUDIT_ACTION_LABEL, errorLogTime } from "@/features/admin/rules";
import type { AuditLog } from "@/features/admin/types";
import styles from "./AuditLogTable.module.css";

export function AuditLogTable({ items }: { items: AuditLog[] }) {
  return (
    <div className={styles.scroll}>
      <table className={styles.table}>
        <thead>
          <tr>
            <th className={styles.at}>시각</th>
            <th className={styles.actor}>관리자</th>
            <th className={styles.action}>조치</th>
            <th>대상</th>
            <th className={styles.note}>사유 · 내용</th>
          </tr>
        </thead>
        <tbody>
          {items.map(({ id, at, actor, action, target, reason, detail }) => (
            <tr key={id}>
              <td className={styles.time}>{errorLogTime(at)}</td>
              <td>{actor ?? "탈퇴한 관리자"}</td>
              <td>{AUDIT_ACTION_LABEL[action] ?? action}</td>
              <td className={styles.text}>{target ?? "-"}</td>
              <td className={styles.text}>
                {detail && <span className={styles.detail}>{detail}</span>}
                {reason}
                {!detail && !reason && "-"}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
