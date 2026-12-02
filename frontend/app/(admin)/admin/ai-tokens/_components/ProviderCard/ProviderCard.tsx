"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button/Button";
import { formatUsd } from "@/features/aitoken/rules";
import type { ProviderTokens } from "@/features/aitoken/types";
import { StateBadge } from "../../../_components/StateBadge/StateBadge";
import { BudgetModal } from "../BudgetModal/BudgetModal";
import styles from "./ProviderCard.module.css";

const KEY_ENV = { anthropic: "ANTHROPIC_ADMIN_KEY", openai: "OPENAI_ADMIN_KEY" } as const;

/** 제공자 하나의 사용 모델과 이번 달 남은 예산 */
export function ProviderCard({ provider }: { provider: ProviderTokens }) {
  const { provider: id, label, models, quotaExhausted, connected, budgetUsd, spentUsd, remainingUsd, usageUnavailable } = provider;
  const [editing, setEditing] = useState(false);
  const used = budgetUsd !== null && spentUsd !== null ? Math.min(100, Math.round((spentUsd / budgetUsd) * 100)) : null;
  return (
    <article className={styles.card} aria-labelledby={`${id}-title`}>
      <div className={styles.top}>
        <h2 id={`${id}-title`} className={styles.name}>
          {label}
        </h2>
        {quotaExhausted ? <StateBadge tone="danger">한도 소진</StateBadge> : connected ? <StateBadge tone="success">연결됨</StateBadge> : <StateBadge tone="muted">키 없음</StateBadge>}
      </div>
      <p className={styles.label}>사용 중인 모델</p>
      {models.length > 0 ? (
        <ul className={styles.models}>
          {models.map((model) => (
            <li key={model} className={styles.model}>
              {model}
            </li>
          ))}
        </ul>
      ) : (
        <p className={styles.muted}>배치한 작업이 없거나 AI 서버에 닿지 못했어요.</p>
      )}
      <p className={styles.label}>남은 한도 (이번 달)</p>
      {remainingUsd !== null ? (
        <>
          <p className={remainingUsd < 0 ? styles.over : styles.value}>{remainingUsd < 0 ? `${formatUsd(-remainingUsd)} 초과` : formatUsd(remainingUsd)}</p>
          <div className={styles.track} role="progressbar" aria-label={`${label} 예산 사용률`} aria-valuenow={used ?? 0} aria-valuemin={0} aria-valuemax={100}>
            <span className={styles.fill} style={{ width: `${used ?? 0}%` }} />
          </div>
          <p className={styles.muted}>
            월 예산 {formatUsd(budgetUsd ?? 0)} 중 {formatUsd(spentUsd ?? 0)} 사용
          </p>
        </>
      ) : (
        <p className={styles.muted}>{note(connected, usageUnavailable, budgetUsd, spentUsd, KEY_ENV[id])}</p>
      )}
      <Button variant="outline" size="lg" className={styles.edit} onClick={() => setEditing(true)}>
        월 예산 {budgetUsd === null ? "정하기" : "바꾸기"}
      </Button>
      <BudgetModal provider={editing ? provider : null} onClose={() => setEditing(false)} />
    </article>
  );
}

function note(connected: boolean, unavailable: boolean, budget: number | null, spent: number | null, env: string) {
  if (!connected) return `서버에 관리자 키(${env})를 넣으면 이번 달 비용을 읽어요.${budget === null ? "" : ` 월 예산은 ${formatUsd(budget)}예요.`}`;
  if (unavailable) return "제공자 사용량을 읽지 못했어요. 잠시 뒤 다시 열어 주세요.";
  return `이번 달 ${formatUsd(spent ?? 0)}를 썼어요. 월 예산을 정하면 남은 한도가 보여요.`;
}
