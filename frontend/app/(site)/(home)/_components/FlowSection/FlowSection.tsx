import type { CSSProperties } from "react";
import Link from "next/link";
import { Waveform } from "@/app/_components/Waveform/Waveform";
import { PATHS } from "@/app/_lib/paths";
import { Icon } from "@/components/ui/Icon/Icon";
import { Chip } from "@/components/ui/Chip/Chip";
import { cn } from "@/lib/cn";
import { PlayOnView } from "../PlayOnView/PlayOnView";
import { SectionHeading } from "../SectionHeading/SectionHeading";
import styles from "./FlowSection.module.css";

const WAVE = [8, 14, 22, 34, 24, 34, 52, 40, 28, 48, 58, 46, 30, 18, 34, 48, 32, 22, 14, 26, 18, 10, 16, 8];

const STEPS = [
  { title: "준비", description: "유형 · 모드 · 장치를 한 화면에서 설정해요", preview: <SettingsPreview /> },
  { title: "말하기", description: "AI 면접관의 질문에 말로 답해요", preview: <AnswerPreview /> },
  { title: "피드백", description: "점수와 총평으로 바로 돌아봐요", preview: <ScorePreview /> },
];

export function FlowSection() {
  return (
    <section id="flow" className={styles.section} aria-labelledby="flow-title">
      <div className={styles.inner}>
        <div className={styles.top}>
          <SectionHeading
            id="flow-title"
            eyebrow="02 — FLOW"
            title="준비부터 피드백까지, 한 번의 흐름으로"
          />
          <Link href={PATHS.guide} className={styles.more}>
            진행 방식 자세히 보기 <Icon name="arrow" />
          </Link>
        </div>
        {/* 보이면 준비 → 말하기 → 피드백 순서로 한 번 움직인다(FlowSection.module.css의 data-play) */}
        <PlayOnView className={styles.steps}>
          {STEPS.map(({ title, description, preview }, i) => (
            <li key={title} className={styles.stepCard}>
              <div className={styles.stepHead}>
                <span className={styles.badge}>0{i + 1}</span>
                <div>
                  <h3 className={styles.stepTitle}>{title}</h3>
                  <p className={styles.description}>{description}</p>
                </div>
              </div>
              <div className={styles.card} aria-hidden="true">
                {preview}
              </div>
            </li>
          ))}
        </PlayOnView>
        <ul className={styles.modes}>
          <li className={styles.mode}>
            <span className={styles.modeIcon}>
              <Icon name="bulb" />
            </span>
            <strong className={styles.modeTitle}>연습 모드</strong>
            <span className={styles.modeText}>시간 제한 없이, 힌트를 보며 천천히</span>
          </li>
          <li className={cn(styles.mode, styles.real)}>
            <span className={styles.modeIcon}>
              <Icon name="timer" />
            </span>
            <strong className={styles.modeTitle}>실전 모드</strong>
            <span className={styles.modeText}>답변당 1~2분, 실제 면접처럼</span>
            <Chip tone="dark">추천</Chip>
          </li>
        </ul>
      </div>
    </section>
  );
}

/** 줄마다 선택 표시가 옮겨 다니는 경로. 키프레임은 FlowSection.module.css의 move-type·move-mode·move-count */
const THUMB_MOVES = [styles.moveType, styles.moveMode, styles.moveCount];

function SettingsPreview() {
  const rows = [
    { label: "유형", options: ["경험", "CS", "인성"], selected: "경험" },
    { label: "모드", options: ["연습", "실전"], selected: "실전" },
    { label: "질문 수", options: ["3", "5", "8"], selected: "5" },
  ];
  return (
    <div className={styles.settings}>
      {rows.map(({ label, options, selected }, i) => (
        <div key={label} className={styles.row}>
          <span className={styles.label}>{label}</span>
          {/* 선택 표시(thumb)가 칸 사이를 옮겨 다니다 고른 칸에 멈춘다. --at은 멈출 칸 번호다 */}
          <span className={styles.segments} style={{ "--count": options.length } as CSSProperties}>
            <span className={cn(styles.thumb, THUMB_MOVES[i])} style={{ "--at": options.indexOf(selected) } as CSSProperties} />
            {options.map((option) => (
              <span key={option} className={styles.segment}>
                {option}
              </span>
            ))}
          </span>
        </div>
      ))}
      <div className={styles.chips}>
        <Chip>카메라 확인됨</Chip>
        <Chip>마이크 확인됨</Chip>
      </div>
    </div>
  );
}

function AnswerPreview() {
  return (
    <div className={styles.answer}>
      <Waveform bars={WAVE} className={styles.wave} />
      <span className={styles.time}>01:12 / 02:00</span>
      <span className={styles.followUp}>
        <Chip>꼬리 질문이 생성됐어요</Chip>
      </span>
    </div>
  );
}

function ScorePreview() {
  const scores = [
    { label: "답변 정확도", className: styles.accuracy },
    { label: "시선 처리", className: styles.gaze },
    { label: "답변 시간", className: styles.duration },
  ];
  return (
    <div className={styles.score}>
      <p className={styles.total}>
        <strong className={styles.totalNumber}>82</strong> 종합 점수
      </p>
      {scores.map(({ label, className }) => (
        <div key={label} className={styles.scoreRow}>
          <span>{label}</span>
          <span className={styles.track}>
            <span className={cn(styles.fill, className)} />
          </span>
        </div>
      ))}
    </div>
  );
}
