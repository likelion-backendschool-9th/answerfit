"use client";

import { useState, useTransition } from "react";
import { changeActiveProviderAction } from "@/features/aitoken/actions";
import { formatUsd } from "@/features/aitoken/rules";
import type { AiProvider, ProviderTokens } from "@/features/aitoken/types";
import { StateBadge } from "../../../_components/StateBadge/StateBadge";
import { BudgetModal } from "../BudgetModal/BudgetModal";
import styles from "./ProviderTable.module.css";

const ADMIN_KEY_ENV = { anthropic: "ANTHROPIC_ADMIN_KEY", openai: "OPENAI_ADMIN_KEY" } as const;

/** 제공자별 연결(AI 서버의 API 키), 전체 기능에 쓸 모델 선택, 이번 달 남은 예산 */
export function ProviderTable({ providers }: { providers: ProviderTokens[] }) {
  const [editing, setEditing] = useState<ProviderTokens | null>(null);
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();

  function use(provider: AiProvider) {
    setError(undefined);
    startTransition(async () => {
      const result = await changeActiveProviderAction(provider).catch(() => ({ error: "모델을 바꾸지 못했어요. 다시 시도해 주세요." }));
      if (result.error) setError(result.error);
    });
  }

  return (
    <>
      {providers.every(({ keyConfigured }) => !keyConfigured) && (
        <p className={styles.notice}>연결된 AI 모델이 없어요. AI 서버에 OPENAI_API_KEY나 ANTHROPIC_API_KEY를 넣으면 고를 수 있어요.</p>
      )}
      {error && (
        <p className={styles.error} role="alert">
          {error}
        </p>
      )}
      <div className={styles.scroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              <th className={styles.name}>AI 모델</th>
              <th className={styles.state}>연결</th>
              <th>배치 모델</th>
              <th className={styles.budget}>이번 달 남은 예산</th>
              <th className={styles.tools}>
                <span className={styles.hidden}>관리</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {providers.map((provider) => {
              const { provider: id, label, models, quotaExhausted, keyConfigured, active, budgetUsd } = provider;
              return (
                <tr key={id} className={active ? styles.current : undefined}>
                  <td>
                    <span className={styles.label}>{label}</span>
                    {active && <StateBadge tone="accent">사용 중</StateBadge>}
                  </td>
                  <td>
                    {!keyConfigured ? <StateBadge tone="muted">연결 안 됨</StateBadge> : quotaExhausted ? <StateBadge tone="danger">한도 소진</StateBadge> : <StateBadge tone="success">연결됨</StateBadge>}
                  </td>
                  <td>
                    {models.length > 0 ? (
                      <ul className={styles.models}>
                        {models.map((model) => (
                          <li key={model}>{model}</li>
                        ))}
                      </ul>
                    ) : (
                      <span className={styles.muted}>—</span>
                    )}
                  </td>
                  <td>
                    <Budget provider={provider} />
                  </td>
                  <td className={styles.action}>
                    {!active && (
                      <button type="button" className={styles.use} disabled={!keyConfigured || pending} title={keyConfigured ? undefined : "API 키가 없어 고를 수 없어요"} aria-label={`${label}를 전체 기능에 쓰기`} onClick={() => use(id)}>
                        이 모델 쓰기
                      </button>
                    )}
                    <button type="button" className={styles.edit} aria-label={`${label} 월 예산 ${budgetUsd === null ? "정하기" : "바꾸기"}`} onClick={() => setEditing(provider)}>
                      예산 {budgetUsd === null ? "정하기" : "바꾸기"}
                    </button>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      <BudgetModal provider={editing} onClose={() => setEditing(null)} />
    </>
  );
}

function Budget({ provider: { provider, label, connected, usageUnavailable, budgetUsd, spentUsd, remainingUsd } }: { provider: ProviderTokens }) {
  if (remainingUsd === null || budgetUsd === null || spentUsd === null) {
    const note = !connected ? `관리자 키(${ADMIN_KEY_ENV[provider]})가 없어 비용을 읽지 못해요` : usageUnavailable ? "사용량을 읽지 못했어요" : `${formatUsd(spentUsd ?? 0)} 사용 · 예산 없음`;
    return (
      <span className={styles.muted}>
        {note}
        {budgetUsd !== null && !connected && ` · 예산 ${formatUsd(budgetUsd)}`}
      </span>
    );
  }
  const used = Math.min(100, Math.round((spentUsd / budgetUsd) * 100));
  return (
    <div className={styles.meter}>
      <p>
        <strong className={remainingUsd < 0 ? styles.over : undefined}>{remainingUsd < 0 ? `${formatUsd(-remainingUsd)} 초과` : formatUsd(remainingUsd)}</strong>
        <span className={styles.muted}>
          {" "}
          / {formatUsd(budgetUsd)}
        </span>
      </p>
      <div className={styles.track} role="progressbar" aria-label={`${label} 예산 사용률`} aria-valuenow={used} aria-valuemin={0} aria-valuemax={100}>
        <span className={styles.fill} style={{ width: `${used}%` }} />
      </div>
    </div>
  );
}
