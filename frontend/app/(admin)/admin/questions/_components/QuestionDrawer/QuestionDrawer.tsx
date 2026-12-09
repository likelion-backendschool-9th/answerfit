"use client";

import { useEffect, useRef, useState, useTransition } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { generateAnswerAction, regenerateAction, removeBankAction, restoreAction, saveBankAction } from "@/features/admin/actions";
import { ANSWER_MAX, HINT_MAX, type DraftErrors } from "@/features/admin/rules";
import type { AdminCategories, BankQuestion, QuestionDraft } from "@/features/admin/types";
import type { QuestionKind } from "@/features/question/types";
import { ConfirmDialog } from "../../../_components/ConfirmDialog/ConfirmDialog";
import { KeywordField } from "../KeywordField/KeywordField";
import styles from "./QuestionDrawer.module.css";

/** question이 없으면 등록이다 */
type Props = { open: boolean; question: BankQuestion | null; categories: AdminCategories; onClose: () => void };

export function QuestionDrawer({ open, question, categories, onClose }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [removing, setRemoving] = useState(false);

  useEffect(() => {
    const element = dialog.current;
    if (!element || !open) return;
    element.showModal();
    return () => element.close();
  }, [open]);

  return (
    <>
      <dialog
        ref={dialog}
        className={styles.drawer}
        aria-label={question ? "질문 수정" : "질문 등록"}
        onCancel={(event) => {
          event.preventDefault();
          onClose();
        }}
      >
        {open && <Form question={question} categories={categories} onClose={onClose} onRemove={() => setRemoving(true)} />}
      </dialog>
      <ConfirmDialog
        open={removing}
        title="질문을 삭제할까요?"
        description="삭제하면 아카이브와 면접 문제에서 빠져요. 신고·검토·지난 면접 기록은 남아요."
        action="삭제하기"
        run={() => removeBankAction(question ? [question.id] : [])}
        onClose={() => setRemoving(false)}
        onDone={onClose}
      />
    </>
  );
}

const KINDS: [QuestionKind, string][] = [
  ["cs", "CS"],
  ["personality", "인성"],
];
const EMPTY: QuestionDraft = { kind: "cs", categoryId: "", text: "", answer: "", hint: "", keywords: [] };
const ANSWER_NOTICE = { generating: "AI가 모범답안을 만드는 중이에요. 답안을 직접 고치면 만드는 중인 결과는 버려져요.", failed: "AI가 모범답안을 만들지 못했어요. 다시 만들거나 직접 써 주세요." } as const;

type FormProps = { question: BankQuestion | null; categories: AdminCategories; onClose: () => void; onRemove: () => void };

function Form({ question, categories, onClose, onRemove }: FormProps) {
  const [draft, setDraft] = useState<QuestionDraft>(
    question ? { kind: question.kind, categoryId: question.categoryId ?? "", text: question.text, answer: question.answer, hint: question.hint, keywords: question.keywords } : EMPTY,
  );
  const [errors, setErrors] = useState<DraftErrors>({});
  const [message, setMessage] = useState<string>();
  const [saving, startSaving] = useTransition();
  const [generating, startGenerating] = useTransition();
  const length = [...draft.answer].length;

  function change(part: Partial<QuestionDraft>) {
    setDraft((before) => ({ ...before, ...part }));
    setErrors((before) => Object.fromEntries(Object.entries(before).filter(([name]) => !(name in part))));
    setMessage(undefined);
  }

  function generate() {
    startGenerating(async () => {
      const result = await generateAnswerAction(draft.text).catch(() => ({ error: "모범답안을 만들지 못했어요. 다시 시도해 주세요." }));
      if ("error" in result) setMessage(result.error);
      else change(result);
    });
  }

  /** 재공개·AI 재생성. 성공하면 창을 닫고 목록을 다시 불러온다 */
  function act(run: () => Promise<{ error?: string }>) {
    startSaving(async () => {
      const result = await run().catch(() => ({ error: "처리하지 못했어요. 다시 시도해 주세요." }));
      if (result.error) setMessage(result.error);
      else onClose();
    });
  }

  function save() {
    startSaving(async () => {
      const result: Awaited<ReturnType<typeof saveBankAction>> = await saveBankAction(question, draft).catch(() => ({ error: "저장하지 못했어요. 다시 시도해 주세요." }));
      if (result.errors) return setErrors(result.errors);
      if (result.error) return setMessage(result.error);
      onClose();
    });
  }

  return (
    <form
      className={styles.form}
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        save();
      }}
    >
      <div className={styles.top}>
        <div>
          {question && (
            <p className={styles.eyebrow}>
              {question.code} · {question.source ? `사용자 ${question.source}` : "관리자"} 등록 · 좋아요 {question.likes}
            </p>
          )}
          <h2 className={styles.title}>{question ? "질문 수정" : "질문 등록"}</h2>
        </div>
        <button type="button" className={styles.close} aria-label="닫기" onClick={onClose}>
          <Icon name="close" />
        </button>
      </div>
      <div className={styles.body}>
        <fieldset className={styles.field}>
          <legend className={styles.label}>
            분류 <Required />
          </legend>
          <div className={styles.kinds}>
            {KINDS.map(([kind, label]) => (
              <label key={kind} className={styles.kind}>
                {/* 등록한 질문의 대분류는 바꿀 수 없다 */}
                <input type="radio" name="kind" className={styles.radio} checked={draft.kind === kind} disabled={question !== null} onChange={() => change({ kind, categoryId: "" })} />
                {label}
              </label>
            ))}
          </div>
          <div className={styles.chips} role="radiogroup" aria-label="카테고리">
            {draft.kind === "personality" && (
              <label className={styles.chip}>
                <input type="radio" name="category" className={styles.radio} checked={draft.categoryId === ""} onChange={() => change({ categoryId: "" })} />
                분류 없음
              </label>
            )}
            {categories[draft.kind].map(({ id, name }) => (
              <label key={id} className={styles.chip}>
                <input type="radio" name="category" className={styles.radio} checked={draft.categoryId === id} onChange={() => change({ categoryId: id })} />
                {name}
              </label>
            ))}
          </div>
          <FieldError text={errors.category} />
        </fieldset>
        <div className={styles.field}>
          <label className={styles.label} htmlFor="drawer-text">
            질문 <Required />
          </label>
          <textarea id="drawer-text" className={styles.textarea} rows={2} value={draft.text} aria-invalid={errors.text ? true : undefined} onChange={(event) => change({ text: event.target.value })} />
          <FieldError text={errors.text} />
        </div>
        <div className={styles.field}>
          <div className={styles.row}>
            <label className={styles.label} htmlFor="drawer-answer">
              모범답안 <Required />
            </label>
            <button type="button" className={styles.generate} disabled={generating} onClick={generate}>
              <Icon name="spinner" size={14} /> {generating ? "만드는 중" : draft.answer ? "AI로 다시 만들기" : "AI로 만들기"}
            </button>
          </div>
          <textarea id="drawer-answer" className={`${styles.textarea} ${styles.answer}`} value={draft.answer} disabled={generating} aria-invalid={errors.answer ? true : undefined} onChange={(event) => change({ answer: event.target.value })} />
          <p className={length > ANSWER_MAX ? styles.over : styles.count}>
            {length} / {ANSWER_MAX.toLocaleString("ko-KR")}
          </p>
          <FieldError text={errors.answer} />
          {question && (question.answerState === "generating" || question.answerState === "failed") && <p className={styles.hint}>{ANSWER_NOTICE[question.answerState]}</p>}
        </div>
        <div className={styles.field}>
          <label className={styles.label} htmlFor="drawer-hint">
            힌트
          </label>
          <p className={styles.hint}>연습 모드에서 지원자가 볼 수 있어요. 비워 두어도 돼요.</p>
          <textarea id="drawer-hint" className={styles.textarea} rows={3} maxLength={HINT_MAX} value={draft.hint} aria-invalid={errors.hint ? true : undefined} onChange={(event) => change({ hint: event.target.value })} />
          <FieldError text={errors.hint} />
        </div>
        <div className={styles.field}>
          <p className={styles.label}>핵심 키워드</p>
          <p className={styles.hint}>면접 답변에 이 키워드가 빠지면 꼬리 질문을 만들어요.</p>
          <KeywordField keywords={draft.keywords} onChange={(keywords) => change({ keywords })} />
          <FieldError text={errors.keywords} />
        </div>
      </div>
      <div className={styles.bottom}>
        {message && (
          <p className={styles.message} role="alert">
            {message}
          </p>
        )}
        {question?.canRestore && (
          <Button variant="outline" disabled={saving} onClick={() => act(() => restoreAction(question.id))}>
            다시 공개
          </Button>
        )}
        {question?.canRegenerate && (
          <Button variant="outline" disabled={saving} onClick={() => act(() => regenerateAction(question.id))}>
            AI로 답안 다시 만들기
          </Button>
        )}
        {question && (
          <button type="button" className={styles.remove} disabled={saving} onClick={onRemove}>
            <Icon name="trash" size={16} /> 질문 삭제
          </button>
        )}
        <Button variant="outline" className={styles.cancel} onClick={onClose} disabled={saving}>
          취소
        </Button>
        <Button variant="accent" type="submit" className={styles.save} disabled={saving || generating}>
          {saving ? "저장 중" : "저장"}
        </Button>
      </div>
    </form>
  );
}

function Required() {
  return <span className={styles.required}>*</span>;
}

function FieldError({ text }: { text?: string }) {
  return (
    text && (
      <p className={styles.error} role="alert">
        {text}
      </p>
    )
  );
}
