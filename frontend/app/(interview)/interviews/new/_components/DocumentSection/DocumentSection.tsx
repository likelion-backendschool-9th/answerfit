"use client";

import { useState } from "react";
import { ButtonLink } from "@/components/ui/Button/Button";
import { useAnalysisRefresh } from "@/features/document/useAnalysisRefresh";
import { Modal } from "@/components/ui/Modal/Modal";
import { DocumentGroupForm } from "@/features/document/components/DocumentGroupForm/DocumentGroupForm";
import { ChoiceCard } from "@/components/ui/ChoiceCard/ChoiceCard";
import { Icon } from "@/components/ui/Icon/Icon";
import { keepDateOf, needsDocuments, TYPE_LABEL } from "@/features/interview/setup";
import type { DocumentGroup, InterviewSetup } from "@/features/interview/types";
import { Section } from "../Section/Section";
import styles from "./DocumentSection.module.css";

type Props = { setup: InterviewSetup; groups: DocumentGroup[]; today: string; onChange: (change: Partial<InterviewSetup>) => void };

export function DocumentSection({ setup, groups, today, onChange }: Props) {
  useAnalysisRefresh(groups);
  const [creating, setCreating] = useState(false);
  // 경험 면접이 없으면(인성만) 서류 없이도 볼 수 있다
  const optional = setup.sections.every(({ type }) => type !== "experience");
  return (
    <div className={styles.panel}>
      <p className={styles.reason}>
        <Icon name="file" size={20} />{" "}
        {optional
          ? "인성 면접은 서류가 없어도 볼 수 있어요. 서류를 고르면 서류에 맞춘 질문이 나와요."
          : `${setup.sections.filter(({ type }) => needsDocuments(type)).map(({ type }) => TYPE_LABEL[type]).join(", ")}을 골라서 아래 서류 정보가 필요해요.`}
      </p>
      <Section
        title="서류 그룹"
        description={
          <>
            자기소개서와 직무기술서로 질문을 만들어요.
            <br />한 번 등록한 그룹은 다음 면접에도 그대로 쓸 수 있어요.
          </>
        }
      >
        <div className={styles.groups} role="radiogroup" aria-label="서류 그룹">
          {optional && (
            <ChoiceCard
              compact
              name="group"
              icon="users"
              title="서류 없이 보기"
              description="공통 인성 질문과 직접 입력한 핵심가치로 진행"
              checked={setup.groupId === null}
              onSelect={() => onChange({ groupId: null })}
            />
          )}
          {groups.map(({ id, name, description, interviewDate, error }) => (
            <ChoiceCard
              compact
              key={id}
              name="group"
              icon="folder"
              title={name}
              description={error ? `오류 · ${error}` : description}
              state={error ? "error" : undefined}
              checked={setup.groupId === id}
              onSelect={() => onChange({ groupId: id, deleteAfter: keepDateOf(interviewDate, today) })}
            />
          ))}
          <button type="button" className={styles.add} onClick={() => setCreating(true)}>
            <span className={styles.addTitle}>
              <Icon name="plus" size={20} /> 새 서류 그룹 등록
            </span>
            <span className={styles.addDescription}>PDF 업로드 · 링크 · 텍스트 붙여넣기</span>
          </button>

        </div>
        <ButtonLink variant="outline" size="lg" className={styles.manage} href="/my/documents">서류 관리·분석</ButtonLink>
      </Section>
      <Modal open={creating} title="새 서류 그룹 등록" onClose={() => setCreating(false)}><DocumentGroupForm onClose={() => setCreating(false)} onCreated={(groupId) => onChange({ groupId })} /></Modal>
    </div>
  );
}
