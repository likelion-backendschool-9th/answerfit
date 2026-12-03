import { ERROR_LEVEL_LABEL, ERROR_SOURCE_LABEL, errorLogTime } from "@/features/admin/rules";
import type { ErrorLog } from "@/features/admin/types";
import { StateBadge } from "../../../_components/StateBadge/StateBadge";
import styles from "./ErrorLogTable.module.css";

/** 로거 이름은 길어서 마지막 부분만 보이고, 펼치면 전체를 보인다 */
const shortLogger = (logger: string) => logger.split(".").at(-1) ?? logger;

export function ErrorLogTable({ items }: { items: ErrorLog[] }) {
  return (
    <div className={styles.scroll}>
      <table className={styles.table}>
        <thead>
          <tr>
            <th className={styles.at}>시각</th>
            <th className={styles.source}>서버</th>
            <th className={styles.level}>수준</th>
            <th className={styles.logger}>위치</th>
            <th>메시지</th>
          </tr>
        </thead>
        <tbody>
          {items.map(({ id, at, source, level, logger, message, exception }) => (
            <tr key={id}>
              <td className={styles.time}>{errorLogTime(at)}</td>
              <td>{ERROR_SOURCE_LABEL[source]}</td>
              <td>
                <StateBadge tone={level === "ERROR" ? "danger" : "warning"}>{ERROR_LEVEL_LABEL[level]}</StateBadge>
              </td>
              <td className={styles.loggerCell} title={logger}>
                {shortLogger(logger)}
              </td>
              <td>
                <details className={styles.details}>
                  <summary className={styles.message}>{message || "(메시지 없음)"}</summary>
                  <dl className={styles.more}>
                    <dt>위치</dt>
                    <dd>{logger}</dd>
                    <dt>예외</dt>
                    <dd>{exception ? <pre className={styles.trace}>{exception}</pre> : "없음"}</dd>
                  </dl>
                </details>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
