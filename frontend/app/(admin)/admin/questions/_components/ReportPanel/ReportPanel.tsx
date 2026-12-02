"use client";

import { useState, useTransition, type CSSProperties } from "react";
import Link from "next/link";
import { Button } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { restoreAction, settleReportsAction } from "@/features/admin/actions";
import { moderationReasonError, REASON_MAX, reportHref, shortTime } from "@/features/admin/rules";
import type { ReportAction, ReportedQuestion } from "@/features/admin/types";
import { ConfirmDialog } from "../../../_components/ConfirmDialog/ConfirmDialog";
import { ReportStatusBadge } from "../ReportStatusBadge/ReportStatusBadge";
import styles from "./ReportPanel.module.css";

/**
 * 고른 처리 대기 신고만 조치한다. 고르지 않은 신고와 그 뒤에 들어온 신고는 그대로 남는다.
 * 숨김(HIDE)과 신고 종료(DISMISS)는 따로이고, 숨긴 질문의 재공개는 신고와 관계없는 별도 동작이다
 */
export function ReportPanel({ report: { id, code, text, status, reportCount, reasons, entries } }: { report: ReportedQuestion }) {
  const waiting = entries.filter(({ pending }) => pending);
  const [checked, setChecked] = useState<string[]>(waiting.map((entry) => entry.id));
  // 조치한 뒤 다시 불러오면 처리된 신고는 고른 것에서 빠진다
  const chosen = checked.filter((entryId) => waiting.some((entry) => entry.id === entryId));
  const [reason, setReason] = useState("");
  const [removing, setRemoving] = useState(false);
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();

  const toggle = (entryId: string) => setChecked(chosen.includes(entryId) ? chosen.filter((one) => one !== entryId) : [...chosen, entryId]);

  /** 먼저 입력을 검사한다. 통과하지 못하면 문구만 보이고 요청은 보내지 않는다 */
  function check() {
    const problem = chosen.length === 0 ? "처리할 신고를 골라 주세요." : moderationReasonError(reason);
    setError(problem);
    return !problem;
  }

  function settle(action: ReportAction) {
    if (!check()) return;
    startTransition(async () => {
      const result = await settleReportsAction(id, chosen, action, reason).catch(() => ({ error: "처리하지 못했어요. 다시 시도해 주세요." }));
      setError(result.error);
    });
  }

  function restore() {
    startTransition(async () => {
      const result = await restoreAction(id).catch(() => ({ error: "다시 공개하지 못했어요. 다시 시도해 주세요." }));
      setError(result.error);
    });
  }

  return (
    <section className={styles.panel} aria-label={`${code} 신고 내용`}>
      <div className={styles.top}>
        <span className={styles.code}>{code}</span>
        <ReportStatusBadge status={status} />
        <Link href={reportHref(null)} scroll={false} className={styles.close} aria-label="닫기">
          <Icon name="close" size={20} />
        </Link>
      </div>
      <h2 className={styles.text}>{text}</h2>
      <h3 className={styles.label}>신고 사유 · 전체 {reportCount}건</h3>
      <ul>
        {reasons.map(({ reason: name, count }) => (
          <li key={name} className={styles.reason}>
            <span className={styles.reasonName}>{name}</span>
            <span className={styles.track}>
              <span className={styles.bar} style={{ "--share": count / Math.max(reportCount, 1) } as CSSProperties} />
            </span>
            <span className={styles.number}>{count}</span>
          </li>
        ))}
      </ul>
      <h3 className={styles.label}>신고 내용 {waiting.length > 0 && `· 처리 대기 ${waiting.length}건 중 ${chosen.length}건 선택`}</h3>
      <ul className={styles.entries}>
        {entries.map(({ id: entryId, reason: name, detail, at, pending: open }, i) => (
          <li key={entryId} className={styles.entry}>
            <label className={styles.pick}>
              {open && <input type="checkbox" checked={chosen.includes(entryId)} onChange={() => toggle(entryId)} aria-label={`신고 ${i + 1} 고르기`} />}
              <span>
                익명 {i + 1} <time className={styles.time}>{shortTime(at)}</time> {!open && <span className={styles.time}>· 처리됨</span>}
              </span>
            </label>
            <p>{detail || name}</p>
          </li>
        ))}
      </ul>
      <div className={styles.bottom}>
        {waiting.length > 0 && (
          <div className={styles.field}>
            <label className={styles.label} htmlFor={`settle-${id}`}>
              조치 사유 <span className={styles.required}>*</span>
            </label>
            <textarea id={`settle-${id}`} className={styles.textarea} rows={3} maxLength={REASON_MAX} value={reason} onChange={(event) => setReason(event.target.value)} />
          </div>
        )}
        {error && (
          <p className={styles.error} role="alert">
            {error}
          </p>
        )}
        {waiting.length > 0 && (
          <>
            <div className={styles.buttons}>
              {status === "waiting" && (
                <Button variant="outline" className={styles.hide} disabled={pending} onClick={() => settle("HIDE")}>
                  <Icon name="eyeOff" size={16} /> 숨김
                </Button>
              )}
              {status !== "deleted" && (
                <Button
                  variant="danger"
                  className={styles.button}
                  disabled={pending}
                  onClick={() => {
                    if (check()) setRemoving(true);
                  }}
                >
                  <Icon name="trash" size={16} /> 삭제
                </Button>
              )}
            </div>
            <Button variant="outline" className={styles.done} disabled={pending} onClick={() => settle("DISMISS")}>
              <Icon name="tick" size={16} /> 문제 없음 · 고른 신고 종료
            </Button>
          </>
        )}
        {status === "hidden" && (
          <Button variant="outline" className={styles.done} disabled={pending} onClick={restore}>
            <Icon name="tick" size={16} /> 다시 공개
          </Button>
        )}
        <p className={styles.note}>숨기면 아카이브와 면접 문제에서 빠지고, 언제든 다시 공개할 수 있어요. 다시 공개해도 신고는 끝나지 않아요.</p>
      </div>
      <ConfirmDialog
        open={removing}
        title="질문을 삭제할까요?"
        description="질문은 아카이브와 면접 문제에서 빠지고, 고른 신고는 처리돼요. 신고·조치 기록은 남아요."
        action="삭제하기"
        run={() => settleReportsAction(id, chosen, "DELETE", reason)}
        onClose={() => setRemoving(false)}
      />
    </section>
  );
}
