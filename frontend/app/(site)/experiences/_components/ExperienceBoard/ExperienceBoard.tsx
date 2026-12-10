"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { PATHS } from "@/app/_lib/paths";
import { Button } from "@/components/ui/Button/Button";
import { FilterChips } from "@/components/ui/FilterChips/FilterChips";
import { Icon } from "@/components/ui/Icon/Icon";
import { SearchField } from "@/components/ui/SearchField/SearchField";
import { roParticle } from "@/components/ui/SearchNote/SearchNote";
import { SelectField } from "@/components/ui/SelectField/SelectField";
import { ACTIVITY_LABEL, customKeywords, emptyExperience, emptyStory, filterExperiences, newId, STORIES_MAX, KEYWORD_GROUPS, TITLE_MAX, titleError, type ExperienceFilter } from "@/features/experience/rules";
import { searchExperiencesAction } from "@/features/experience/actions";
import { addressId, saveExperience } from "@/features/experience/saver";
import { ACTIVITY_TYPES, type Column, type Experience, type Patch } from "@/features/experience/types";
import { cn } from "@/lib/cn";
import { DetailPanel } from "../DetailPanel/DetailPanel";
import { ExperienceCards } from "../ExperienceCards/ExperienceCards";
import { cellKey, ExperienceTable, type CellStatus, type FocusRequest, type RowHeight } from "../ExperienceTable/ExperienceTable";
import { PasteImport } from "../PasteImport/PasteImport";
import { RemoveDialog } from "../RemoveDialog/RemoveDialog";
import styles from "./ExperienceBoard.module.css";

const NO_FILTER: ExperienceFilter = { type: null, keyword: "", query: "" };
const ROW_HEIGHTS: [RowHeight, string][] = [
  ["one", "한 줄"],
  ["two", "두 줄"],
  ["all", "전체"],
];
/** 저장됨 체크가 보이는 시간 */
const SAVED_MS = 1500;
/** "제목은 비울 수 없어요" 안내가 보이는 시간 */
const NOTICE_MS = 2000;
/** globals.css의 모바일 기준과 같다. 모바일에는 표가 없어 새 경험을 상세 화면에서 적는다 */
const DESKTOP = "(min-width: 40rem)";
/** 검색어를 다 친 뒤에 서버에 묻는다 */
const SEARCH_DELAY_MS = 250;
const isFailure = (value: CellStatus | undefined): value is { error: string; expId: string } => typeof value === "object" && "error" in value;

/** items가 null이면 불러오는 중이다(행 스켈레톤) */
export function ExperienceBoard({ items: loaded }: { items: Experience[] | null }) {
  const router = useRouter();
  const [items, setItems] = useState(loaded ?? []);
  // 상세 화면에서 저장하고 돌아오면 서버가 새 목록을 준다
  const [source, setSource] = useState(loaded);
  const [filter, setFilter] = useState(NO_FILTER);
  const [rowHeight, setRowHeight] = useState<RowHeight>("one");
  const [status, setStatus] = useState<Record<string, CellStatus>>({});
  const [focus, setFocus] = useState<FocusRequest | null>(null);
  const [openId, setOpenId] = useState<string | null>(null);
  const [selectedIds, setSelectedIds] = useState<ReadonlySet<string>>(() => new Set());
  const [removeIds, setRemoveIds] = useState<string[]>([]);
  /** 제목을 정하기 전이라 저장하지 않은 임시 행 */
  const [drafts, setDrafts] = useState<string[]>([]);
  const [pasting, setPasting] = useState(false);
  /** 서버가 비슷한 말까지 넓혀 찾은 결과. query가 지금 검색어와 같을 때만 쓴다 */
  const [hits, setHits] = useState<{ query: string; ids: ReadonlySet<string>; interpreted: string | null } | null>(null);
  const query = filter.query.trim();
  useEffect(() => {
    if (!query) return;
    let current = true;
    const timer = setTimeout(async () => {
      const { hits: result } = await searchExperiencesAction(query);
      // 실패하면 글자 그대로 찾은 결과만 보여 준다
      if (current && result) setHits({ query, ids: new Set(result.ids), interpreted: result.interpretedKeyword });
    }, SEARCH_DELAY_MS);
    return () => {
      current = false;
      clearTimeout(timer);
    };
  }, [query]);
  const found = hits?.query === query ? hits : null;
  if (loaded !== source) {
    setSource(loaded);
    setItems(loaded ?? []);
    setSelectedIds(new Set());
  }
  const loading = loaded === null;
  // 저장 전이거나 방금 고친 행은 서버가 모르므로 화면에서도 글자 그대로 찾는다
  const shown = filterExperiences(items, filter, (item) => found?.ids.has(addressId(item.id)) ?? false);
  const selectableIds = new Set(shown.filter((item) => !drafts.includes(item.id)).map((item) => item.id));
  const visibleSelection = new Set([...selectableIds].filter((id) => selectedIds.has(id)));
  const custom = customKeywords(items);
  const filtered = filter.type !== null || filter.keyword !== "" || filter.query.trim() !== "";
  // 건수와 상태 표시줄은 저장 전 임시 행을 세지 않는다
  const saved = items.filter((item) => !drafts.includes(item.id));
  const dropDraft = (expId: string) => setDrafts((current) => current.filter((id) => id !== expId));

  function changeFilter(next: ExperienceFilter) {
    setFilter(next);
    setSelectedIds(new Set());
  }

  function selectOne(id: string, checked: boolean) {
    setSelectedIds((current) => {
      const next = new Set(current);
      if (checked) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  function discardRemoved(ids: string[]) {
    const removed = new Set(ids);
    setItems((list) => list.filter(({ id }) => !removed.has(id)));
    setDrafts((list) => list.filter((id) => !removed.has(id)));
    setSelectedIds((current) => new Set([...current].filter((id) => !removed.has(id))));
    setRemoveIds((current) => current.filter((id) => !removed.has(id)));
    setStatus((current) => Object.fromEntries(Object.entries(current).filter(([key]) => !removed.has(key.split(":", 1)[0]))));
  }

  function setCell(key: string, value: CellStatus | null) {
    setStatus((current) => {
      const next = { ...current };
      if (value) next[key] = value;
      else delete next[key];
      return next;
    });
  }

  /** 셀을 고칠 때마다 경험 하나를 통째로 저장한다. 실패하면 그 셀에 오류와 다시 시도를 띄운다 */
  async function save(experience: Experience, key: string): Promise<{ error?: string }> {
    if (titleError(experience.title)) {
      setCell(key, null);
      return {};
    }
    setCell(key, "saving");
    const result = await saveExperience(experience).catch(() => ({ error: "저장하지 못했어요. 다시 시도해 주세요." }));
    if (result.error) {
      setCell(key, { error: result.error, expId: experience.id });
      return result;
    }
    setCell(key, "saved");
    // 그사이 다시 고쳐 저장 중이면 그 상태를 지우지 않는다
    setTimeout(() => setStatus((current) => (current[key] === "saved" ? Object.fromEntries(Object.entries(current).filter(([name]) => name !== key)) : current)), SAVED_MS);
    return result;
  }

  /**
   * 패널에서 고친 값. 응답을 기다리지 않고 표에 먼저 넣는다. 그래야 저장 중에 패널을 다시 열어도 새 값에서 이어 적는다.
   * 패널을 닫은 뒤 실패하면 제목 칸에 오류와 다시 시도가 보인다.
   */
  function saveFromPanel(next: Experience) {
    setItems((list) => list.map((item) => (item.id === next.id ? next : item)));
    dropDraft(next.id);
    return save(next, cellKey(next.id, "title"));
  }

  /** 실패한 셀을 지금 화면의 값으로 다시 저장한다 */
  function retry(key: string) {
    const failure = status[key];
    const experience = isFailure(failure) && items.find((item) => item.id === failure.expId);
    if (experience) void save(experience, key);
  }

  /**
   * 제목을 비우고 나가면 저장하지 않는다. 임시 행이면 행을 없애고,
   * 저장된 행이면 이전 제목을 그대로 두고 "제목은 비울 수 없어요"를 잠깐 보여 준다.
   */
  function change(expId: string, column: Column, patch: Patch, storyId?: string) {
    const key = cellKey(expId, column, storyId);
    if (column === "title" && !patch.title?.trim()) {
      if (drafts.includes(expId)) {
        setItems((list) => list.filter((item) => item.id !== expId));
        return dropDraft(expId);
      }
      setCell(key, { notice: "제목은 비울 수 없어요" });
      setTimeout(() => setStatus((current) => (typeof current[key] === "object" && "notice" in current[key] ? Object.fromEntries(Object.entries(current).filter(([name]) => name !== key)) : current)), NOTICE_MS);
      return;
    }
    const current = items.find((item) => item.id === expId);
    if (!current) return;
    const next = { ...current, ...patch };
    setItems((list) => list.map((item) => (item.id === expId ? next : item)));
    if (column === "title") dropDraft(expId);
    void save(next, key);
  }

  /** 맨 아래에 임시 행을 더하고 제목 칸을 바로 편집한다. 제목을 적어야 저장된다 */
  function add() {
    if (!window.matchMedia(DESKTOP).matches) return router.push(PATHS.experience(newId()));
    const row = emptyExperience(newId(), newId());
    setItems((list) => [...list, row]);
    setDrafts((current) => [...current, row.id]);
    // 새 행이 필터에 가려지지 않게 조건을 푼다
    if (filtered) changeFilter(NO_FILTER);
    setFocus({ key: row.id, expId: row.id, column: "title", edit: true });
  }

  /** 같은 경험을 다른 역량으로 나눠 쓰도록 빈 역량 줄을 맨 아래에 더하고, 그 줄의 키워드 칸을 고른다 */
  function addStory(expId: string) {
    const current = items.find((item) => item.id === expId);
    if (!current || current.stories.length >= STORIES_MAX) return;
    const story = emptyStory(newId());
    const next = { ...current, stories: [...current.stories, story] };
    setItems((list) => list.map((item) => (item.id === expId ? next : item)));
    // 제목이 없는 임시 행이면 save가 저장하지 않고 화면에만 둔다
    void save(next, cellKey(expId, "keywords", story.id));
    setFocus({ key: story.id, expId, storyId: story.id, column: "keywords", edit: false });
  }

  function duplicate(expId: string) {
    const original = items.find((item) => item.id === expId);
    if (!original) return;
    const copy = { ...original, id: newId(), title: `${original.title} (복사)`.slice(0, TITLE_MAX), stories: original.stories.map((story) => ({ ...story, id: newId() })) };
    setItems((list) => list.flatMap((item) => (item.id === expId ? [item, copy] : [item])));
    void save(copy, cellKey(copy.id, "title"));
  }

  const opened = items.find((item) => item.id === openId) ?? null;
  const blank = saved.filter((item) => item.stories.some((story) => !story.content.trim())).length;
  const statusText = [
    filtered ? `${shown.length}개 표시 / 전체 ${saved.length}개` : `경험 ${saved.length}개`,
    found?.interpreted && `‘${found.interpreted}’${roParticle(found.interpreted)} 넓혀 찾음`,
    blank > 0 && `활동 내용 안 적은 경험 ${blank}개`,
  ].filter(Boolean).join(" · ");
  const failures = Object.keys(status).filter((key) => isFailure(status[key]));
  const saveState = Object.values(status).includes("saving") ? (
    <span className={styles.muted}>저장 중…</span>
  ) : failures.length > 0 ? (
    <span className={styles.failed}>
      저장 실패 {failures.length}건 ·{" "}
      <button type="button" className={styles.link} onClick={() => failures.forEach(retry)}>
        다시 시도
      </button>
    </span>
  ) : (
    <span className={styles.allSaved}>
      <Icon name="tick" size={14} /> 모든 변경사항이 저장됨
    </span>
  );
  const pasteLink = (
    <button type="button" className={styles.link} onClick={() => setPasting(true)}>
      엑셀에서 붙여넣기
    </button>
  );

  return (
    <>
      <div className={styles.top}>
        <div>
          <h1 className={styles.title}>내 경험 정리하기</h1>
          <p className={styles.description}>짧은 내용은 표에서 바로 적고, 긴 내용은 행을 열어서 적어요. 작성한 내용은 면접 평가에 반영되어 피드백을 받을 수 있어요.</p>
        </div>
        <div className={styles.buttons}>
          <Button variant="outline" className={styles.button} disabled={loading} onClick={() => setPasting(true)}>
            붙여넣기로 가져오기
          </Button>
          <Button className={styles.button} disabled={loading} onClick={add}>
            <Icon name="plus" size={18} /> 경험 추가
          </Button>
        </div>
      </div>

      <div className={styles.sheet}>
        <div className={styles.ribbon}>
          <FilterChips
            label="활동 구분"
            chips={[
              { label: "전체", count: saved.length, current: filter.type === null, onSelect: () => changeFilter({ ...filter, type: null }) },
              ...ACTIVITY_TYPES.map((type) => ({ label: ACTIVITY_LABEL[type], count: saved.filter((item) => item.type === type).length, current: filter.type === type, onSelect: () => changeFilter({ ...filter, type }) })),
            ]}
          />
          <div className={styles.tools}>
            <SelectField label="키워드" value={filter.keyword} options={{ "": "모든 키워드" }} groups={{ ...KEYWORD_GROUPS, ...(custom.length > 0 && { "내 키워드": custom }) }} onChange={(event) => changeFilter({ ...filter, keyword: event.target.value })} />
            <SearchField label="제목·내용 검색" size="sm" className={styles.search} value={filter.query} onChange={(event) => changeFilter({ ...filter, query: event.target.value })} />
            <div className={styles.segments} role="radiogroup" aria-label="행 높이">
              <span className={styles.segmentsLabel} aria-hidden="true">
                행 높이
              </span>
              {ROW_HEIGHTS.map(([value, label]) => (
                <button key={value} type="button" role="radio" aria-checked={rowHeight === value} className={styles.segment} onClick={() => setRowHeight(value)}>
                  {label}
                </button>
              ))}
            </div>
            <Button variant="outline" className={cn(styles.button, styles.bulkDelete)} disabled={visibleSelection.size === 0}
              onClick={() => setRemoveIds([...visibleSelection])}>
              <Icon name="trash" size={16} />
              {visibleSelection.size > 0 ? `선택 삭제 (${visibleSelection.size})` : "선택 삭제"}
            </Button>
          </div>
        </div>

        <div className={styles.view}>
          <div className={styles.desktop}>
            <ExperienceTable
              items={loading ? null : shown}
              rowHeight={rowHeight}
              status={status}
              custom={custom}
              focus={focus}
              saveState={<span role="status">{saveState}</span>}
              empty={
                filtered ? (
                  <p className={styles.muted}>조건에 맞는 경험이 없어요.</p>
                ) : (
                  <div className={styles.empty}>
                    <p>아직 정리한 경험이 없어요. 첫 행을 추가해 보세요.</p>
                    <Button className={styles.button} onClick={add}>
                      경험 추가
                    </Button>
                    {pasteLink}
                  </div>
                )
              }
              onChange={change}
              selection={{
                selectableIds, selectedIds: visibleSelection, onSelect: selectOne,
                onSelectAll: (checked) => setSelectedIds(checked ? selectableIds : new Set()),
              }}
              onRetry={retry}
              onOpen={setOpenId}
              onAddStory={addStory}
              onDuplicate={duplicate}
              onRemove={(id) => setRemoveIds([id])}
              onAdd={add}
            />
          </div>
          <div className={styles.mobile}>
            {!loading && shown.length === 0 ? (
              <div className={cn(styles.empty, styles.box)}>
                <p>{filtered ? "조건에 맞는 경험이 없어요." : "아직 정리한 경험이 없어요."}</p>
                {!filtered && (
                  <Button className={styles.button} onClick={add}>
                    경험 추가
                  </Button>
                )}
              </div>
            ) : (
              <ExperienceCards items={loading ? null : shown} />
            )}
          </div>
        </div>

        {/* 엑셀의 상태 표시줄 */}
        <div className={styles.statusBar}>
          <p className={styles.status} aria-live="polite">
            {loading ? "불러오는 중…" : statusText}
          </p>
          <p className={styles.hint}>방향키 이동 · Enter 편집 · Tab 다음 칸 · Esc 취소 · 역량을 나눠 쓰려면 ⋯ 역량 추가</p>
        </div>
      </div>

      <DetailPanel
        experience={opened}
        custom={custom}
        onSave={saveFromPanel}
        onClose={() => setOpenId(null)}
      />
      <PasteImport open={pasting} onClose={() => setPasting(false)} onImported={(rows) => setItems((list) => [...list, ...rows])} />
      <RemoveDialog
        ids={removeIds}
        onClose={() => setRemoveIds([])}
        onRemoved={discardRemoved}
      />
    </>
  );
}
