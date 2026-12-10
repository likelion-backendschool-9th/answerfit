import { useState } from "react";
import Link from "next/link";
import { PATHS } from "@/app/_lib/paths";
import { Icon } from "@/components/ui/Icon/Icon";
import { Markdown } from "@/components/ui/Markdown/Markdown";
import { hasExperienceFit, rateFit, type ResultItem } from "@/features/interview/result";
import type { RelatedQuestions } from "@/features/question/types";
import { cn } from "@/lib/cn";
import { RatingBadge } from "../RatingBadge/RatingBadge";
import styles from "./FeedbackCard.module.css";

export function FeedbackCard({ item, related }: { item: ResultItem; related: RelatedQuestions }) {
  const [opened, setOpened] = useState<string | null>(null);
  const fit = item.experienceFit;
  const fitRating = rateFit(fit?.level ?? null);
  return (
    <section aria-labelledby="feedback-title">
      <h4 id="feedback-title" className={styles.heading}>
        <Icon name="bulb" size={18} /> AI 피드백
      </h4>
      <div className={styles.card}>
        <div className={styles.part}>
          <h5 className={styles.label}>총평</h5>
          <Markdown className={styles.comment}>{item.comment}</Markdown>
        </div>
        {item.keywordChecks.length > 0 && (
          <div className={styles.part}>
            <h5 className={styles.label}>핵심 키워드 체크</h5>
            <ul className={styles.chips}>
              {item.keywordChecks.map(({ keyword, said }) => {
                const look = cn(styles.check, said ? styles.said : styles.missed);
                const open = opened === keyword;
                const body = (
                  <>
                    <Icon name={said ? "tick" : "close"} size={14} />
                    {keyword}
                    <span className={styles.hidden}>{said ? " (말함)" : " (놓침)"}</span>
                  </>
                );
                return (
                  <li key={keyword}>
                    {!said && Object.hasOwn(related, keyword) ? (
                      <button type="button" className={cn(look, styles.toggle)} aria-expanded={open} onClick={() => setOpened(open ? null : keyword)}>
                        {body}
                        <Icon name={open ? "up" : "down"} size={14} />
                      </button>
                    ) : (
                      <span className={look}>{body}</span>
                    )}
                  </li>
                );
              })}
            </ul>
            {opened !== null && (
              <section className={styles.related} aria-labelledby="related-title">
                <h6 id="related-title" className={styles.relatedTitle}>
                  {opened} 관련 CS 질문
                </h6>
                <ul>
                  {related[opened].map(({ id, category, text }) => (
                    <li key={id}>
                      <Link href={PATHS.question(id)} className={styles.relatedLink}>
                        <span className={styles.relatedText}>
                          <span className={styles.relatedCategory}>{category}</span>
                          {text}
                        </span>
                        <Icon name="chevron" size={16} />
                      </Link>
                    </li>
                  ))}
                </ul>
              </section>
            )}
          </div>
        )}
        {hasExperienceFit(fit) && (
          <div className={styles.part}>
            <h5 className={styles.label}>경험 적합도</h5>
            <dl className={styles.fit}>
              <div className={styles.fitRow}>
                <dt>답한 경험</dt>
                <dd>
                  {fit.usedTitle ?? "등록한 경험 중에서 찾지 못했어요"} {fitRating && <RatingBadge rating={fitRating} />}
                </dd>
              </div>
              {fit.recommendedTitle && (
                <div className={styles.fitRow}>
                  <dt>더 맞을 수 있는 경험</dt>
                  <dd>{fit.recommendedTitle}</dd>
                </div>
              )}
            </dl>
            {fit.comment && <p className={styles.comment}>{fit.comment}</p>}
            {fit.mismatch && (
              <p className={styles.mismatch}>
                <Icon name="info" size={16} />
                <span>
                  <strong>등록한 내용과 다르게 말한 부분</strong> {fit.mismatch}
                </span>
              </p>
            )}
          </div>
        )}
        <div className={styles.part}>
          <h5 className={styles.label}>심화 학습 키워드</h5>
          <ul className={styles.chips}>
            {item.keywords.map((keyword) => (
              <li key={keyword} className={styles.keyword}>
                <Icon name="bookmark" size={14} /> {keyword}
              </li>
            ))}
          </ul>
        </div>
        <div className={styles.part}>
          <h5 className={cn(styles.label, styles.tipLabel)}>
            <Icon name="bulb" size={16} /> 면접관 팁
          </h5>
          <p className={styles.comment}>{item.tip}</p>
        </div>
      </div>
    </section>
  );
}
