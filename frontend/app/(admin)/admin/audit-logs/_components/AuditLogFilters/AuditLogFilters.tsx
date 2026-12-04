"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Button } from "@/components/ui/Button/Button";
import { SelectField } from "@/components/ui/SelectField/SelectField";
import { AUDIT_ACTION_LABEL, auditLogsHref, type AuditLogQuery } from "@/features/admin/rules";
import type { AuditAction } from "@/features/admin/types";
import styles from "./AuditLogFilters.module.css";

/** 관리자와 조치는 고르면 바로 거르고, 기간은 두 날짜를 고른 뒤 적용한다 */
export function AuditLogFilters({ query, actors }: { query: AuditLogQuery; actors: Record<string, string> }) {
  const router = useRouter();
  const [since, setSince] = useState(query.since);
  const [until, setUntil] = useState(query.until);
  const reversed = since !== "" && until !== "" && since > until;
  const go = (change: Partial<AuditLogQuery>) => router.push(auditLogsHref(query, change), { scroll: false });
  return (
    <form
      className={styles.filters}
      aria-label="이력 조건"
      onSubmit={(event) => {
        event.preventDefault();
        if (!reversed) go({ since, until });
      }}
    >
      <SelectField label="관리자" options={{ "": "모든 관리자", ...actors }} value={query.actorId ?? ""} onChange={(event) => go({ actorId: event.target.value || null })} />
      <SelectField label="조치" options={{ "": "모든 조치", ...AUDIT_ACTION_LABEL }} value={query.action ?? ""} onChange={(event) => go({ action: (event.target.value || null) as AuditAction | null })} />
      <span className={styles.period}>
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
          <Button type="button" variant="outline" className={styles.button} onClick={() => go({ since: "", until: "" })}>
            기간 지우기
          </Button>
        )}
      </span>
    </form>
  );
}
