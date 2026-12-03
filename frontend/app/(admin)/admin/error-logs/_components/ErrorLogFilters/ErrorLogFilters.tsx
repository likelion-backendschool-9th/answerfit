"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Button } from "@/components/ui/Button/Button";
import { errorLogsHref, type ErrorLogQuery } from "@/features/admin/rules";
import styles from "./ErrorLogFilters.module.css";

/** 서울 날짜로 기간을 고른다. 비우면 보관 중인 14일 전체다 */
export function ErrorLogFilters({ query }: { query: ErrorLogQuery }) {
  const router = useRouter();
  const [since, setSince] = useState(query.since);
  const [until, setUntil] = useState(query.until);
  const reversed = since !== "" && until !== "" && since > until;
  return (
    <form
      className={styles.filters}
      aria-label="기간"
      onSubmit={(event) => {
        event.preventDefault();
        if (!reversed) router.push(errorLogsHref(query, { since, until }), { scroll: false });
      }}
    >
      <label className={styles.field}>
        <span className={styles.label}>시작일</span>
        <input type="date" className={styles.input} value={since} max={until || undefined} onChange={(event) => setSince(event.target.value)} />
      </label>
      <span aria-hidden="true">~</span>
      <label className={styles.field}>
        <span className={styles.label}>종료일</span>
        <input type="date" className={styles.input} value={until} min={since || undefined} onChange={(event) => setUntil(event.target.value)} />
      </label>
      <Button type="submit" variant="outline" className={styles.button} disabled={reversed}>
        적용
      </Button>
      {(query.since || query.until) && (
        <Button type="button" variant="outline" className={styles.button} onClick={() => router.push(errorLogsHref(query, { since: "", until: "" }), { scroll: false })}>
          기간 지우기
        </Button>
      )}
    </form>
  );
}
