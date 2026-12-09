"use client";

import { useEffect, useId, useLayoutEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Chip } from "@/components/ui/Chip/Chip";
import { Icon } from "@/components/ui/Icon/Icon";
import { SelectField } from "@/components/ui/SelectField/SelectField";
import { TextField } from "@/components/ui/TextField/TextField";
import { ACTIVITY_LABEL, emptyExperience, emptyStory, experienceError, isCustomKeyword, LONG_MAX, newId, SHORT_MAX, STORIES_MAX, TITLE_MAX, titleError, toExperience } from "@/features/experience/rules";
import { saveExperience } from "@/features/experience/saver";
import type { ActivityType, Experience, Story } from "@/features/experience/types";
import { PeriodPicker } from "../PeriodPicker/PeriodPicker";
import { RemoveDialog } from "../RemoveDialog/RemoveDialog";
import { KeywordPicker } from "../KeywordPicker/KeywordPicker";
import styles from "./ExperienceForm.module.css";

/** 입력이 멈추고 이만큼 지나면 저장한다. 글자마다 저장 요청을 보내지 않기 위해서다 */
const SAVE_DELAY_MS = 600;

type SaveState = "idle" | "saving" | "saved" | { error: string };

type Props = {
  /** null이면 새 경험이다 */
  experience: Experience | null;
  /** 새 경험일 때 쓸 임시 ID */
  draftId?: string;
  custom: string[];
  /** 저장하는 일. 패널은 표가 맡아 응답 전에 표의 값부터 바꾼다 */
  onSave?: (experience: Experience) => Promise<{ error?: string }>;
  /** 있으면 맨 아래에 경험 삭제 버튼을 두고, 지운 뒤 부른다 */
  onRemoved?: () => void;
  /** 맨 위 제목의 단계. 패널은 h2, 모바일 상세 화면은 h1 */
  heading?: "h1" | "h2";
  /** 있으면 좁은 화면에서 제목 줄 끝에 닫기 버튼을 둔다. 패널이 화면을 다 덮어 바탕을 누를 수 없을 때 쓴다 */
  onClose?: () => void;
};

/**
 * 경험의 모든 칸. 아래쪽에서 같은 경험을 역량별로 나눠 적는다.
 * 고칠 때마다 저장한다. 제목이 없거나 기간이 틀리면 저장하지 않고 그 칸에 알린다. 닫힐 때 기다리던 저장은 바로 보낸다.
 */
export function ExperienceForm({ experience, draftId, custom, onSave = saveExperience, onRemoved, heading: Heading = "h2", onClose }: Props) {
  const [draft, setDraft] = useState(() => experience ?? emptyExperience(draftId ?? newId(), newId()));
  const [titleTouched, setTitleTouched] = useState(false);
  const [saveState, setSaveState] = useState<SaveState>("idle");
  /** 서버에 있는 경험인지. 저장한 적 없는 새 경험은 지울 것이 없다 */
  const [stored, setStored] = useState(experience !== null);
  const [removing, setRemoving] = useState(false);
  const removed = useRef(false);
  const latest = useRef(draft);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const save = useRef(onSave);
  useLayoutEffect(() => {
    save.current = onSave;
  });

  function persist(next: Experience) {
    // 저장은 없는 경험을 새로 만들기도 하므로, 지운 뒤에는 보내지 않는다
    if (removed.current) return;
    const checked = toExperience(next);
    if (!checked || experienceError(checked)) return setSaveState("idle");
    // 화면의 값은 경험·역량 행 ID가 모두 있다(임시 ID 포함). 다듬은 값에 그 ID를 그대로 둔다
    const clean = checked as Experience;
    setSaveState("saving");
    save
      .current(clean)
      .catch(() => ({ error: "저장하지 못했어요." }))
      .then((result) => {
        if (result.error) return setSaveState({ error: result.error });
        setSaveState("saved");
        setStored(true);
      });
  }

  /** 기다리던 저장이 있으면 바로 보낸다 */
  function flush() {
    if (timer.current === undefined) return;
    clearTimeout(timer.current);
    timer.current = undefined;
    persist(latest.current);
  }

  function update(next: Experience) {
    latest.current = next;
    setDraft(next);
    clearTimeout(timer.current);
    timer.current = setTimeout(() => {
      timer.current = undefined;
      persist(latest.current);
    }, SAVE_DELAY_MS);
  }

  // 패널을 닫거나 화면을 떠나 사라질 때, 기다리던 저장이 있으면 바로 보낸다
  // 사라질 때 한 번만 실행한다. 값은 ref로 읽는다
  const leave = useRef(flush);
  useLayoutEffect(() => {
    leave.current = flush;
  });
  useEffect(() => () => leave.current(), []);

  const set = (patch: Partial<Experience>) => update({ ...latest.current, ...patch });
  const setStory = (id: string, patch: Partial<Story>) => update({ ...latest.current, stories: latest.current.stories.map((story) => (story.id === id ? { ...story, ...patch } : story)) });

  return (
    <form className={styles.form} noValidate onSubmit={(event) => event.preventDefault()}>
      <div className={styles.top}>
        <Heading className={styles.title}>{draft.title || "새 경험"}</Heading>
        <SaveIcon state={saveState} onRetry={() => persist(latest.current)} />
        {onClose && (
          <button type="button" className={styles.close} aria-label="닫기" onClick={onClose}>
            <Icon name="close" size={20} />
          </button>
        )}
      </div>
      <div className={styles.body}>
        <section className={styles.section} aria-label="경험 정보">
          <TextField
            label="제목 *"
            value={draft.title}
            maxLength={TITLE_MAX}
            error={(titleTouched && titleError(draft.title)) || undefined}
            onChange={(event) => {
              setTitleTouched(true);
              set({ title: event.target.value });
            }}
          />
          <div className={styles.field}>
            <span className={styles.label}>구분</span>
            <SelectField label="구분" value={draft.type ?? ""} options={{ "": "선택 안 함", ...ACTIVITY_LABEL }} onChange={(event) => set({ type: (event.target.value || null) as ActivityType | null })} />
          </div>
          <div className={styles.field} role="group" aria-labelledby="period-label">
            <span id="period-label" className={styles.label}>
              기간
            </span>
            <PeriodPicker value={draft} onChange={set} />
          </div>
          <div className={styles.pair}>
            <TextField label="소속" value={draft.organization} maxLength={SHORT_MAX} onChange={(event) => set({ organization: event.target.value })} />
            <TextField label="역할" value={draft.role} maxLength={SHORT_MAX} onChange={(event) => set({ role: event.target.value })} />
          </div>
        </section>

        <section className={styles.section} aria-labelledby="stories-heading">
          <div className={styles.sectionHead}>
            <h3 id="stories-heading" className={styles.heading}>
              역량별로 나눠 쓰기 <span className={styles.count}>{draft.stories.length}</span>
            </h3>
            <p className={styles.hint}>같은 경험이라도 보여 줄 역량마다 행을 나눠 활동 내용과 성과를 따로 적어요.</p>
          </div>
          <ol className={styles.stories}>
            {draft.stories.map((story, index) => (
              <StoryFields
                key={story.id}
                story={story}
                index={index}
                custom={custom}
                removable={draft.stories.length > 1}
                onChange={(patch) => setStory(story.id, patch)}
                onRemove={() => set({ stories: latest.current.stories.filter(({ id }) => id !== story.id) })}
              />
            ))}
          </ol>
          <Button variant="outline" className={styles.addStory} disabled={draft.stories.length >= STORIES_MAX} onClick={() => set({ stories: [...latest.current.stories, emptyStory(newId())] })}>
            <Icon name="plus" size={18} /> 역량 행 추가
          </Button>
        </section>
        {onRemoved && stored && (
          <Button
            variant="outline"
            className={styles.removeAll}
            onClick={() => {
              // 기다리던 저장을 먼저 보내, 지운 뒤에 저장이 나가 경험이 되살아나지 않게 한다
              flush();
              setRemoving(true);
            }}
          >
            <Icon name="trash" size={18} /> 경험 삭제
          </Button>
        )}
      </div>
      {onRemoved && (
        <RemoveDialog
          ids={removing ? [draft.id] : []}
          onClose={() => setRemoving(false)}
          onRemoved={() => {
            removed.current = true;
            onRemoved();
          }}
        />
      )}
    </form>
  );
}

/** 제목 옆 저장 표시. 저장 중에는 회색 원이 돌고, 다 저장되면 체크, 실패하면 다시 시도 버튼이다 */
function SaveIcon({ state, onRetry }: { state: SaveState; onRetry: () => void }) {
  if (state === "saving")
    return (
      <span className={styles.saving} role="img" aria-label="저장 중">
        <Icon name="spinner" size={18} />
      </span>
    );
  if (state === "saved")
    return (
      <span className={styles.saved} role="img" aria-label="모든 변경사항이 저장됨">
        <Icon name="tick" size={18} />
      </span>
    );
  if (typeof state === "object")
    return (
      <button type="button" className={styles.failed} aria-label={`저장 실패: ${state.error} 다시 시도`} title="저장 실패 · 다시 시도" onClick={onRetry}>
        <Icon name="retry" size={18} />
      </button>
    );
  return null;
}

type StoryProps = { story: Story; index: number; custom: string[]; removable: boolean; onChange: (patch: Partial<Story>) => void; onRemove: () => void };

/** 역량 행 하나. 키워드 선택기는 길어서 접어 둔다 */
function StoryFields({ story, index, custom, removable, onChange, onRemove }: StoryProps) {
  const id = useId();
  return (
    <li className={styles.story}>
      <div className={styles.storyHead}>
        <span className={styles.storyNumber}>역량 {index + 1}</span>
        <span className={styles.storyKeywords}>
          {story.keywords.length > 0 ? (
            story.keywords.map((keyword) => (
              <Chip key={keyword} size="sm" dashed={isCustomKeyword(keyword)}>
                {keyword}
              </Chip>
            ))
          ) : (
            <span className={styles.hint}>아직 역량 키워드가 없어요</span>
          )}
        </span>
        {removable && (
          <button type="button" className={styles.remove} aria-label={`역량 ${index + 1} 삭제`} onClick={onRemove}>
            <Icon name="trash" size={18} />
          </button>
        )}
      </div>
      <details className={styles.picker}>
        <summary>역량 키워드 고르기</summary>
        <KeywordPicker value={story.keywords} custom={custom} onChange={(keywords) => onChange({ keywords })} />
      </details>
      <div className={styles.field}>
        <label htmlFor={`${id}-content`} className={styles.label}>
          활동 내용
        </label>
        <textarea id={`${id}-content`} className={styles.textarea} rows={6} maxLength={LONG_MAX} placeholder="이 역량이 드러난 상황, 맡은 일, 행동을 적어요." value={story.content} onChange={(event) => onChange({ content: event.target.value })} />
      </div>
      <div className={styles.field}>
        <label htmlFor={`${id}-result`} className={styles.label}>
          성과
        </label>
        <textarea id={`${id}-result`} className={styles.textarea} rows={3} maxLength={LONG_MAX} placeholder="숫자로 말할 수 있는 결과가 있으면 함께 적어요." value={story.result} onChange={(event) => onChange({ result: event.target.value })} />
      </div>
    </li>
  );
}
