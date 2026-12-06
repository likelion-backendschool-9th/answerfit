import type { CSSProperties } from "react";
import { Chip } from "@/components/ui/Chip/Chip";
import { Icon, type IconName } from "@/components/ui/Icon/Icon";
import { cn } from "@/lib/cn";
import { LoopVideo } from "../LoopVideo/LoopVideo";
import { SectionHeading } from "../SectionHeading/SectionHeading";
import styles from "./FeedbackSection.module.css";

const SCORES: { label: string; value: string; ratio: number; icon: IconName; tone: string }[] = [
  { label: "답변 정확도", value: "86", ratio: 0.86, icon: "check", tone: styles.good },
  { label: "시선 처리", value: "78", ratio: 0.78, icon: "eye", tone: styles.normal },
  { label: "답변 시간", value: "02:14", ratio: 0.62, icon: "timer", tone: styles.slow },
];

const KEYWORDS = ["Dirty Read", "Phantom Read", "MVCC"];

/** 결과 화면을 미리 보여 주는 예시. 누를 수 있는 것은 없다. 녹화 영상, 점수, 총평만 남겨 한눈에 읽히게 한다 */
export function FeedbackSection() {
  return (
    <section className={styles.section} aria-labelledby="feedback-title">
      <div className={styles.inner}>
        <SectionHeading dark id="feedback-title" eyebrow="03 — FEEDBACK" title="말한 그대로, 숫자와 문장으로 돌려받으세요" />
        <div className={styles.grid}>
          <div className={styles.video}>
            {/* 녹화 영상 예시(소리 없는 MP4, 첫 장면을 포스터로 먼저 보인다. 동작 줄이기 설정이면 재생하지 않는다). 얼굴 가이드·인식 알림은 면접 화면(CheckStep, DeviceChips)과 같은 모양으로 그 위에 그린다 */}
            <div className={styles.stage}>
              <LoopVideo className={styles.clip} src="/images/feedback-interview.mp4" poster="/images/feedback-interview.jpg" aria-hidden="true" />
              <p className={styles.question}>
                <span className={styles.number}>Q 02</span> 트랜잭션 격리 수준을 설명해 주세요
              </p>
              <span className={styles.tracking}>
                <Icon name="face" size={16} /> 시선 인식 중<span className={styles.dot} />
              </span>
              <svg className={styles.guide} viewBox="0 0 210 274" aria-hidden="true">
                <ellipse cx="105" cy="137" rx="103" ry="135" />
              </svg>
              <p className={styles.found}>
                <span className={styles.foundIcon}>
                  <Icon name="check" size={18} />
                </span>
                얼굴이 가이드 안에 들어왔어요
              </p>
            </div>
            <div className={styles.timeline} aria-hidden="true">
              <span className={styles.played} />
              <span className={cn(styles.away, styles.first)} />
              <span className={cn(styles.away, styles.second)} />
              <span className={cn(styles.away, styles.third)} />
              <span className={styles.head} />
            </div>
            <div className={styles.videoBottom}>
              <p className={styles.legend}>시선 이탈 구간 3곳</p>
              <p className={styles.time}>01:18 / 02:14</p>
            </div>
          </div>
          <div className={styles.result}>
            <div className={cn(styles.card, styles.total)}>
              <div className={styles.gauge}>
                <svg viewBox="0 0 100 100" className={styles.ring} aria-hidden="true">
                  <circle cx="50" cy="50" r="44" className={styles.ringTrack} />
                  <circle cx="50" cy="50" r="44" pathLength="100" className={styles.ringValue} style={{ "--ratio": 82 } as CSSProperties} />
                </svg>
                <strong className={styles.bigNumber}>82</strong>
              </div>
              <div>
                <p className={styles.label}>종합 점수</p>
                <p className={styles.totalText}>이번 면접은 준수했어요</p>
              </div>
              <Chip tone="dark">지난 회차보다 +6</Chip>
            </div>
            <dl className={styles.tiles}>
              {SCORES.map(({ label, value, ratio, icon, tone }) => (
                <div key={label} className={cn(styles.card, styles.tile, tone)}>
                  <dt className={styles.tileLabel}>
                    <Icon name={icon} size={16} /> {label}
                  </dt>
                  <dd className={styles.value}>{value}</dd>
                  <span className={styles.bar} aria-hidden="true">
                    <span style={{ "--ratio": ratio } as CSSProperties} />
                  </span>
                </div>
              ))}
            </dl>
            <div className={cn(styles.card, styles.comment)}>
              <h3 className={styles.commentTitle}>
                <Icon name="message" size={16} /> AI 총평
              </h3>
              <p className={styles.commentText}>실전처럼 소리 내어 끝까지 답하셨어요. 개념 정의는 정확했지만, 격리 수준별 이상 현상을 예시로 들면 더 설득력 있어요. 아래 키워드는 질문 아카이브에서 복습하고, 같은 유형으로 다시 면접을 보며 점수 변화를 확인해 보세요.</p>
              <p className={styles.keywordsTitle}>질문 아카이브에서 복습할 키워드</p>
              <p className={styles.keywords}>
                {KEYWORDS.map((keyword) => (
                  <Chip key={keyword} tone="dark">
                    {keyword}
                  </Chip>
                ))}
              </p>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
