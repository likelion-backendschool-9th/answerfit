"use client";

import { ChoiceCard } from "@/components/ui/ChoiceCard/ChoiceCard";
import type { IconName } from "@/components/ui/Icon/Icon";
import { chooseMode, chooseType, COMPANY_LABEL, COUNTS, hasPersonality, KEEP_MAX_DAYS, MAX_SECTIONS, sectionsNeedDocuments, SPEED_LABEL, TYPE_LABEL, VOICE_LABEL } from "@/features/interview/setup";
import type { DocumentGroup, InterviewSetup, InterviewType, SpeechSpeed, SpeechVoice } from "@/features/interview/types";
import { CoreValueField } from "../CoreValueField/CoreValueField";
import { DocumentSection } from "../DocumentSection/DocumentSection";
import { KeepDateField } from "../KeepDateField/KeepDateField";
import { Section } from "../Section/Section";
import styles from "./InfoStep.module.css";

type Props = { setup: InterviewSetup; groups: DocumentGroup[]; today: string; onChange: (setup: InterviewSetup) => void };

const TYPES: { type: InterviewType; icon: IconName; description: string }[] = [
  { type: "experience", icon: "file", description: "자소서 · 직무기술서로 만든 심층 질문" },
  { type: "cs", icon: "message", description: "문제 은행 질문 + 답변 따라 꼬리 질문" },
  { type: "personality", icon: "users", description: "가치관 · 협업 경험을 묻는 인성 질문" },
  { type: "pt", icon: "chart", description: "AI·IT 이슈 기사 골라 20분 준비 → 6분 견해 발표 → 질문" },
];
/** 공기업 PT는 기사 대신 NCS 발표과제(정보기술운영·개발)에서 고른다 */
const PUBLIC_PT_DESCRIPTION = "NCS 발표과제 골라 20분 준비 → 6분 발표 → 질문";

export function InfoStep({ setup, groups, today, onChange }: Props) {
  const set = (change: Partial<InterviewSetup>) => onChange({ ...setup, ...change });
  const { sections } = setup;
  const real = setup.mode === "real";
  const bundled = sections.length > 1;
  const documents = sectionsNeedDocuments(sections);
  const personality = hasPersonality(sections);
  const order = (type: InterviewType) => sections.findIndex((section) => section.type === type) + 1;
  const setCount = (type: InterviewType, count: number) => set({ sections: sections.map((section) => (section.type === type ? { ...section, count } : section)) });
  return (
    <>
      <div className={styles.group}>
        <Section title="기업 구분" description="어떤 기업의 면접을 준비하는지 골라 주세요.">
          <div className={styles.modes} role="radiogroup" aria-label="기업 구분">
            <ChoiceCard compact name="company" icon="landmark" title={COMPANY_LABEL.public} description="공공기관 · 공사 · 공단" checked={setup.company === "public"} onSelect={() => set({ company: "public" })} />
            <ChoiceCard compact name="company" icon="building" title={COMPANY_LABEL.private} description="대기업 · 중견기업 · 스타트업" checked={setup.company === "private"} onSelect={() => set({ company: "private" })} />
          </div>
        </Section>
        <Section title="진행 방식">
          <div className={styles.modes} role="radiogroup" aria-label="진행 방식">
            <ChoiceCard compact name="mode" icon="bulb" title="연습 모드" description="시간 제한 없음 · 힌트 보기 · 꼬리 질문 직접 선택" checked={setup.mode === "practice"} onSelect={() => set({ mode: "practice", sections: chooseMode(sections, "practice") })} />
            <ChoiceCard compact name="mode" icon="timer" title="실전 모드" description="답변당 1~2분 · 힌트 없음 · 꼬리 질문 자동 진행" checked={setup.mode === "real"} onSelect={() => set({ mode: "real", sections: chooseMode(sections, "real") })} />
          </div>
        </Section>
        <Section
          title="면접 유형"
          description={real ? `실전 모드는 ${MAX_SECTIONS}개까지 골라 한 번에 볼 수 있어요. 누른 순서대로 진행해요(PT 제외).` : "어떤 면접을 연습할지 골라 주세요."}
        >
          <div className={styles.types} role={real ? "group" : "radiogroup"} aria-label="면접 유형">
            {TYPES.map(({ type, icon, description }) => (
              <ChoiceCard
                compact
                multiple={real}
                key={type}
                name="type"
                icon={icon}
                title={bundled && order(type) > 0 ? `${order(type)}. ${TYPE_LABEL[type]}` : TYPE_LABEL[type]}
                description={type === "pt" && setup.company === "public" ? PUBLIC_PT_DESCRIPTION : description}
                checked={order(type) > 0}
                onSelect={() => set({ sections: chooseType(setup, type) })}
              />
            ))}
          </div>
        </Section>
      </div>
      <div className={styles.group}>
        <Section title="질문 수" description={`${bundled ? "유형마다 " : ""}3~8개 중에서 골라 주세요. 꼬리 질문은 개수에 포함되지 않아요.`}>
          <div className={styles.countRows}>
            {sections.map(({ type, count: chosen }, index) => (
              <div key={type} className={styles.countRow}>
                {bundled && (
                  <span className={styles.countLabel}>
                    {index + 1}. {TYPE_LABEL[type]}
                  </span>
                )}
                <div className={styles.counts} role="radiogroup" aria-label={bundled ? `${TYPE_LABEL[type]} 질문 수` : "질문 수"}>
                  {COUNTS.map((count) => (
                    <label key={count} className={styles.count}>
                      <input type="radio" name={`count-${type}`} className={styles.input} checked={chosen === count} onChange={() => setCount(type, count)} />
                      {count}
                    </label>
                  ))}
                </div>
              </div>
            ))}
          </div>
        </Section>
        <Section title="면접관 목소리" description="질문을 읽어 줄 목소리와 빠르기예요. 다음 단계에서 미리 들어 볼 수 있어요.">
          <div className={styles.voice}>
            <div className={styles.counts} role="radiogroup" aria-label="목소리">
              {(Object.keys(VOICE_LABEL) as SpeechVoice[]).map((voice) => (
                <label key={voice} className={styles.option}>
                  <input type="radio" name="voice" className={styles.input} checked={setup.voice === voice} onChange={() => set({ voice })} />
                  {VOICE_LABEL[voice]}
                </label>
              ))}
            </div>
            <div className={styles.counts} role="radiogroup" aria-label="말하는 속도">
              {(Object.keys(SPEED_LABEL) as SpeechSpeed[]).map((speed) => (
                <label key={speed} className={styles.option}>
                  <input type="radio" name="speed" className={styles.input} checked={setup.speed === speed} onChange={() => set({ speed })} />
                  {SPEED_LABEL[speed]}
                </label>
              ))}
            </div>
          </div>
        </Section>
      </div>
      <div className={styles.group}>
        <Section title="영상 보관 기간" description={`이날이 지나면 녹화 영상이 삭제돼요. 실제 면접 기간으로 선택하세요. 최대 ${KEEP_MAX_DAYS}일까지 보관할 수 있어요.`}>
          <KeepDateField value={setup.deleteAfter} today={today} onChange={(deleteAfter) => set({ deleteAfter })} />
        </Section>
      </div>
      {(documents || personality) && (
        <div className={styles.group}>
          {personality && (
            <Section title="회사 핵심가치 (선택)" description="지원하는 회사의 인재상이나 핵심가치를 적으면 가치 질문과 컬처핏 평가에 활용해요. 직접 입력하거나 서류에서 추출한 핵심가치가 없으면 컬처핏은 평가하지 않아요.">
              <CoreValueField values={setup.coreValues} onChange={(coreValues) => set({ coreValues })} />
            </Section>
          )}
          {documents && <DocumentSection setup={setup} groups={groups} today={today} onChange={set} />}
        </div>
      )}
    </>
  );
}
