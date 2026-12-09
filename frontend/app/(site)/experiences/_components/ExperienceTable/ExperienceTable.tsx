"use client";

import { useEffect, useRef, useState, type KeyboardEvent, type ReactNode } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Checkbox } from "@/components/ui/Checkbox/Checkbox";
import { Chip } from "@/components/ui/Chip/Chip";
import { Icon } from "@/components/ui/Icon/Icon";
import { ACTIVITY_LABEL, formatPeriod, isCustomKeyword, LONG_MAX, periodError, SHORT_MAX, TITLE_MAX } from "@/features/experience/rules";
import { ACTIVITY_TYPES, type Column, type Experience, type Patch, type Story } from "@/features/experience/types";
import { cn } from "@/lib/cn";
import { resizeByKey, startResize } from "../../_lib/drag";
import { PeriodPicker } from "../PeriodPicker/PeriodPicker";
import { Popover, type CloseReason } from "../Popover/Popover";
import { KeywordPicker } from "../KeywordPicker/KeywordPicker";
import styles from "./ExperienceTable.module.css";

/** error는 저장 실패(빨간 테두리·다시 시도), notice는 잠깐 보여 주는 안내(테두리 없음)다 */
export type CellStatus = "saving" | "saved" | { error: string; expId: string } | { notice: string };
export type RowHeight = "one" | "two" | "all";
/** 역량 열은 역량 행마다 상태가 따로라 storyId를 붙인다 */
export const cellKey = (expId: string, column: Column, storyId?: string) => (storyId ? `${expId}:${column}:${storyId}` : `${expId}:${column}`);
/** 이 셀을 고른다(edit이면 바로 편집한다). key가 바뀔 때마다 한 번 따른다. storyId가 없으면 첫 역량 줄이다 */
export type FocusRequest = { key: string; expId: string; storyId?: string; column: Column; edit: boolean };

/**
 * story가 true인 열(키워드·활동 내용·성과)은 역량마다 줄을 나누고, 나머지는 경험 하나에 한 칸으로 병합한다.
 * width는 처음 폭(px)이고 머리글 오른쪽 끝을 끌어 바꾼다. 활동 내용은 폭을 정하지 않아 남는 폭을 모두 쓴다.
 */
const COLUMNS: { key: Column; label: string; story: boolean; width: number | null }[] = [
  { key: "title", label: "제목", story: false, width: 208 },
  { key: "type", label: "구분", story: false, width: 104 },
  { key: "period", label: "기간", story: false, width: 184 },
  { key: "organization", label: "소속", story: false, width: 128 },
  { key: "role", label: "역할", story: false, width: 120 },
  { key: "keywords", label: "키워드", story: true, width: 176 },
  { key: "content", label: "활동 내용", story: true, width: null },
  { key: "result", label: "성과", story: true, width: 240 },
];
const DEFAULT_WIDTHS = Object.fromEntries(COLUMNS.flatMap(({ key, width }) => (width ? [[key, width]] : []))) as Partial<Record<Column, number>>;
const COLUMN_MIN = 64;
const COLUMN_MAX = 720;
/** 행 번호 열과 행 버튼 열의 폭. 활동 내용 열은 CONTENT_MIN보다 좁아지지 않는다 */
const NUMBER_WIDTH = 72;
const ACTIONS_WIDTH = 72;
const CONTENT_MIN = 320;
/** 표 안에서 바로 적는 칸과 그 글자 수. 나머지 칸은 누르면 팝오버가 열린다 */
const TEXT_MAX: Partial<Record<Column, number>> = { title: TITLE_MAX, organization: SHORT_MAX, role: SHORT_MAX };
type LongColumn = "content" | "result";
const isLong = (column: Column): column is LongColumn => column === "content" || column === "result";
const LAST = COLUMNS.length - 1;
const SKELETON_ROWS = 6;
/** 행 높이 "한 줄"에서 보이는 키워드 칩 수. 나머지는 +n으로 줄인다 */
const KEYWORDS_SHOWN = 3;
/** 엑셀처럼 열에 붙이는 글자. 수식 입력줄의 셀 주소(B3)에 쓴다 */
const LETTERS = "ABCDEFGH";
const BLANK_LABEL = "활동 내용을 아직 안 적었어요";
const colOf = (column: Column) => COLUMNS.findIndex(({ key }) => key === column);

/** 시트의 한 줄은 역량 하나다. 행 번호·경험 열·행 버튼은 경험의 첫 줄에만 그리고 아래로 병합한다 */
type Line = { exp: Experience; story: Story; storyIndex: number; first: boolean; expIndex: number };

/** 수식 입력줄에 보이는 셀 내용 */
function cellText({ exp, story }: Line, column: Column) {
  switch (column) {
    case "type":
      return exp.type ? ACTIVITY_LABEL[exp.type] : "";
    case "period":
      return formatPeriod(exp) ?? "";
    case "keywords":
      return story.keywords.join(", ");
    case "content":
    case "result":
      return story[column];
    default:
      return exp[column];
  }
}

/** 고친 값을 경험에 넣을 모양으로. 역량 열이면 그 역량만 바꾼 stories다 */
const patchOf = ({ exp, story }: Line, column: Column, value: Partial<Story> | Patch): Patch =>
  COLUMNS[colOf(column)].story ? { stories: exp.stories.map((item) => (item.id === story.id ? { ...item, ...value } : item)) } : (value as Patch);

type Editing = { expId: string; storyId: string; column: Column; draft: string; anchor: HTMLElement | null };

type Props = {
  /** 보이는 경험. null이면 불러오는 중이다 */
  items: Experience[] | null;
  rowHeight: RowHeight;
  status: Record<string, CellStatus>;
  custom: string[];
  focus: FocusRequest | null;
  empty: ReactNode;
  /** 표 위 오른쪽에 두는 전체 저장 상태 */
  saveState: ReactNode;
  /** storyId는 역량 열을 고쳤을 때만 있다(셀 상태를 역량마다 띄운다) */
  onChange: (expId: string, column: Column, patch: Patch, storyId?: string) => void;
  onRetry: (key: string) => void;
  selection: {
    selectableIds: ReadonlySet<string>;
    selectedIds: ReadonlySet<string>;
    onSelect: (id: string, checked: boolean) => void;
    onSelectAll: (checked: boolean) => void;
  };
  onOpen: (expId: string) => void;
  /** 경험 아래에 빈 역량 줄을 더한다 */
  onAddStory: (expId: string) => void;
  onDuplicate: (expId: string) => void;
  onRemove: (expId: string) => void;
  onAdd: () => void;
};

/** 엑셀처럼 셀을 골라 고치는 표. 경험 하나가 번호 하나이고, 역량을 나눠 쓰면 역량 열만 줄이 나뉜다 */
export function ExperienceTable({ items, rowHeight, status, custom, focus, empty, saveState, selection, onChange, onRetry, onOpen, onAddStory, onDuplicate, onRemove, onAdd }: Props) {
  const table = useRef<HTMLTableElement>(null);
  const [active, setActive] = useState<{ expId: string; storyId: string; col: number } | null>(null);
  const [editing, setEditing] = useState<Editing | null>(null);
  const [menu, setMenu] = useState<{ expId: string; anchor: HTMLElement } | null>(null);
  const refocus = useRef(false);
  const [seenFocus, setSeenFocus] = useState<string | null>(null);
  const [widths, setWidths] = useState(DEFAULT_WIDTHS);
  const rows = items ?? [];
  const { selectableIds, selectedIds, onSelect, onSelectAll } = selection;
  const allSelected = selectableIds.size > 0 && selectedIds.size === selectableIds.size;
  const partlySelected = selectedIds.size > 0 && !allSelected;
  const lines: Line[] = rows.flatMap((exp, expIndex) => exp.stories.map((story, storyIndex) => ({ exp, story, storyIndex, first: storyIndex === 0, expIndex })));
  const tableWidth = NUMBER_WIDTH + ACTIONS_WIDTH + CONTENT_MIN + Object.values(widths).reduce((sum, width) => sum + width, 0);
  const resize = (column: Column) => (width: number) => setWidths((current) => ({ ...current, [column]: width }));

  /** 경험 열이면 그 경험의 첫 줄로 맞춘다(병합한 셀은 첫 줄에만 있다) */
  function normalize(line: number, col: number) {
    if (COLUMNS[col].story) return line;
    while (line > 0 && !lines[line].first) line -= 1;
    return line;
  }
  const exists = (line: number, col: number) => COLUMNS[col].story || lines[line].first;
  const indexOf = (expId: string, storyId: string, col: number) => lines.findIndex(({ exp, story, first }) => exp.id === expId && (COLUMNS[col].story ? story.id === storyId : first));

  if (focus && focus.key !== seenFocus) {
    const target = rows.find(({ id }) => id === focus.expId);
    if (target) {
      setSeenFocus(focus.key);
      const storyId = focus.storyId ?? target.stories[0].id;
      setActive({ expId: focus.expId, storyId, col: colOf(focus.column) });
      if (focus.edit) setEditing({ expId: focus.expId, storyId, column: focus.column, draft: "", anchor: null });
    }
  }

  const activeLine = active ? indexOf(active.expId, active.storyId, active.col) : -1;

  // 편집을 마치거나 키보드로 움직이거나 새 행을 고르라는 요청이 오면 고른 셀로 포커스를 돌려준다
  const focusedKey = useRef<string | null>(null);
  useEffect(() => {
    const requested = focus !== null && focus.key === seenFocus && focusedKey.current !== focus.key;
    if ((!refocus.current && !requested) || editing || !active || activeLine < 0) return;
    refocus.current = false;
    if (requested) focusedKey.current = focus.key;
    const cell = table.current?.querySelector<HTMLElement>(`[data-cell="${activeLine}:${active.col}"]`);
    cell?.focus();
    cell?.scrollIntoView({ block: "nearest", inline: "nearest" });
  });

  function select(line: number, col: number) {
    setActive({ expId: lines[line].exp.id, storyId: lines[line].story.id, col });
    refocus.current = true;
  }

  function edit(line: number, col: number, anchor: HTMLElement, typed?: string) {
    const target = lines[line];
    const column = COLUMNS[col].key;
    setActive({ expId: target.exp.id, storyId: target.story.id, col });
    setEditing({ expId: target.exp.id, storyId: target.story.id, column, draft: typed ?? (TEXT_MAX[column] ? cellText(target, column) : ""), anchor });
  }

  function finish() {
    setEditing(null);
    refocus.current = true;
  }

  /** 바뀐 값만 저장한다. 제목은 비우고 나가도 알린다: 화면이 임시 행을 없애거나 이전 제목으로 되돌린다 */
  function apply(expId: string, storyId: string, column: Column, value: Partial<Story> | Patch) {
    const target = lines.find(({ exp, story }) => exp.id === expId && story.id === storyId);
    if (!target) return;
    const patch = patchOf(target, column, value);
    const changed = Object.entries(patch).some(([key, next]) => JSON.stringify(target.exp[key as keyof Experience]) !== JSON.stringify(next));
    if (changed || (column === "title" && !patch.title)) onChange(expId, column, patch, COLUMNS[colOf(column)].story ? storyId : undefined);
  }

  function commit(value: Partial<Story> | Patch) {
    if (editing) apply(editing.expId, editing.storyId, editing.column, value);
    finish();
  }

  /** Tab 순서로 by칸 옮긴 셀. 병합으로 비어 있는 자리는 건너뛴다. 표 밖이면 null */
  function step(line: number, col: number, by: number) {
    let at = line * COLUMNS.length + col + by;
    while (at >= 0 && at < lines.length * COLUMNS.length && !exists(Math.floor(at / COLUMNS.length), at % COLUMNS.length)) at += by;
    if (at < 0 || at >= lines.length * COLUMNS.length) return null;
    return { line: Math.floor(at / COLUMNS.length), col: at % COLUMNS.length };
  }

  function move(key: string, line: number, col: number, back: boolean): { line: number; col: number } | null | undefined {
    switch (key) {
      case "ArrowUp": {
        const above = normalize(line, col) - 1;
        return above >= 0 ? { line: normalize(above, col), col } : null;
      }
      case "ArrowDown": {
        let below = line + 1;
        if (!COLUMNS[col].story) while (below < lines.length && !lines[below].first) below += 1;
        return below < lines.length ? { line: below, col } : null;
      }
      case "ArrowLeft":
        return col > 0 ? { line: normalize(line, col - 1), col: col - 1 } : null;
      case "ArrowRight":
        return col < LAST ? { line: normalize(line, col + 1), col: col + 1 } : null;
      case "Tab":
        return step(line, col, back ? -1 : 1);
    }
    return undefined;
  }

  function onCellKey(event: KeyboardEvent<HTMLTableCellElement>, line: number, col: number) {
    if (event.target !== event.currentTarget) return;
    const target = move(event.key, line, col, event.shiftKey);
    if (target !== undefined) {
      // 표 끝에서 누른 Tab은 브라우저에 맡겨 표 밖으로 나간다
      if (target === null) return event.key === "Tab" ? undefined : event.preventDefault();
      event.preventDefault();
      return select(target.line, target.col);
    }
    if (event.key === "Enter" || event.key === "F2") {
      event.preventDefault();
      return edit(line, col, event.currentTarget);
    }
    // 고른 칸에서 바로 글자를 치면 그 글자로 편집을 시작한다
    if (TEXT_MAX[COLUMNS[col].key] && event.key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey) {
      event.preventDefault();
      edit(line, col, event.currentTarget, event.key);
    }
  }

  const editingLine = editing && lines.find(({ exp, story }) => exp.id === editing.expId && story.id === editing.storyId);
  const current = lines[activeLine];
  const activeColumn = active && current ? COLUMNS[active.col].key : null;
  const address = current && activeColumn ? `${LETTERS[active!.col]}${current.expIndex + 1}${COLUMNS[active!.col].story && current.exp.stories.length > 1 ? ` · 역량 ${current.storyIndex + 1}` : ""}` : "";

  return (
    <div className={styles.sheet}>
      <div className={styles.formula}>
        <span className={styles.address} aria-label="선택한 셀">
          {address}
        </span>
        <span className={styles.fx} aria-hidden="true">
          fx
        </span>
        {current && activeColumn ? (
          <FormulaInput
            key={`${current.exp.id}:${current.story.id}:${activeColumn}:${cellText(current, activeColumn)}`}
            label={COLUMNS[active!.col].label}
            value={cellText(current, activeColumn)}
            max={TEXT_MAX[activeColumn] ?? (isLong(activeColumn) ? LONG_MAX : undefined)}
            multiline={isLong(activeColumn)}
            onCommit={(value) => apply(current.exp.id, current.story.id, activeColumn, { [activeColumn]: value.trim() })}
            onDone={() => select(activeLine, active!.col)}
          />
        ) : (
          <input className={styles.formulaInput} aria-label="셀 내용" placeholder="셀을 고르면 내용이 여기에 보여요" disabled />
        )}
        <div className={styles.saveState}>{saveState}</div>
      </div>
      <div className={styles.scroll}>
        <table ref={table} className={styles.table} style={{ minWidth: tableWidth }} role="grid" aria-label="경험 목록" aria-busy={items === null} data-height={rowHeight}>
          <colgroup>
            <col style={{ width: NUMBER_WIDTH }} />
            {COLUMNS.map(({ key }) => (
              <col key={key} style={{ width: widths[key] }} />
            ))}
            <col style={{ width: ACTIONS_WIDTH }} />
          </colgroup>
          <thead>
            <tr>
              <th scope="col" className={styles.number}>
                <Checkbox aria-label="표시된 경험 모두 선택" checked={allSelected} disabled={selectableIds.size === 0}
                  ref={(input) => { if (input) input.indeterminate = partlySelected; }}
                  onChange={(event) => onSelectAll(event.target.checked)}>
                  {null}
                </Checkbox>
              </th>
              {COLUMNS.map(({ key, label }, col) => (
                <th key={key} scope="col" className={cn(key === "title" && styles.sticky, active?.col === col && activeColumn && styles.current)}>
                  <span className={styles.letter} aria-hidden="true">
                    {LETTERS[col]}
                  </span>
                  {label}
                  {key === "title" && <span className={styles.required}>*</span>}
                  {widths[key] !== undefined && (
                    <span
                      role="separator"
                      aria-orientation="vertical"
                      aria-label={`${label} 열 폭`}
                      aria-valuenow={widths[key]}
                      aria-valuemin={COLUMN_MIN}
                      aria-valuemax={COLUMN_MAX}
                      tabIndex={0}
                      title="끌어서 폭 조절 · 두 번 누르면 처음 폭"
                      className={styles.resizer}
                      onPointerDown={(event) => startResize(event, widths[key]!, "right", COLUMN_MIN, COLUMN_MAX, resize(key))}
                      onKeyDown={(event) => resizeByKey(event, widths[key]!, "right", COLUMN_MIN, COLUMN_MAX, resize(key))}
                      onDoubleClick={() => resize(key)(DEFAULT_WIDTHS[key]!)}
                    />
                  )}
                </th>
              ))}
              <th scope="col" className={styles.actions}>
                <span className={styles.hidden}>행 버튼</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {items === null &&
              Array.from({ length: SKELETON_ROWS }, (_, row) => (
                <tr key={row}>
                  {Array.from({ length: COLUMNS.length + 2 }, (_, col) => (
                    <td key={col} className={cn(col === 0 && styles.number, col === 1 && styles.sticky)}>
                      <span className={styles.bone} />
                    </td>
                  ))}
                </tr>
              ))}
            {items?.length === 0 && (
              <tr>
                <td colSpan={COLUMNS.length + 2} className={styles.empty}>
                  {empty}
                </td>
              </tr>
            )}
            {lines.map((line, index) => {
              const { exp, story, first, expIndex } = line;
              const span = exp.stories.length;
              const name = exp.title || "새 경험";
              return (
                <tr key={story.id} className={cn(expIndex % 2 === 1 && styles.band)}>
                  {/* 번호는 경험 단위다. 맨 위에 두고, 역량 줄만큼 아래는 구분선 없이 빈칸으로 병합한다 */}
                  {first && (
                    <td rowSpan={span} className={cn(styles.number, current?.exp.id === exp.id && styles.current)}>
                      {exp.stories.some(({ content }) => !content.trim()) && (
                        <span className={styles.dot} role="img" aria-label={BLANK_LABEL} tabIndex={0}>
                          <span className={styles.tip} aria-hidden="true">
                            {BLANK_LABEL}
                          </span>
                        </span>
                      )}
                      {selectableIds.has(exp.id) ? (
                        <Checkbox aria-label={`${name} ${expIndex + 1}행 선택`} checked={selectedIds.has(exp.id)}
                          onChange={(event) => onSelect(exp.id, event.target.checked)}>
                          {expIndex + 1}
                        </Checkbox>
                      ) : expIndex + 1}
                    </td>
                  )}
                  {COLUMNS.map(({ key, label, story: perStory }, col) => {
                    if (!exists(index, col)) return null;
                    const isActive = active && activeLine >= 0 ? index === activeLine && active.col === col : index === 0 && col === 0;
                    const isEditing = editing?.expId === exp.id && editing.column === key && (!perStory || editing.storyId === story.id);
                    const stateKey = cellKey(exp.id, key, perStory ? story.id : undefined);
                    const state = status[stateKey];
                    const failed = typeof state === "object" && "error" in state ? state.error : null;
                    const notice = typeof state === "object" && "notice" in state ? state.notice : null;
                    const inline = isEditing && TEXT_MAX[key] !== undefined;
                    return (
                      <td
                        key={key}
                        data-cell={`${index}:${col}`}
                        rowSpan={perStory ? undefined : span}
                        tabIndex={isActive && !inline ? 0 : -1}
                        aria-selected={isActive}
                        aria-invalid={failed ? true : undefined}
                        className={cn(styles.cell, key === "title" && styles.sticky, isActive && styles.active, isEditing && styles.editing, failed && styles.error)}
                        onClick={(event) => {
                          if (isEditing) return;
                          if (!TEXT_MAX[key] || isActive) edit(index, col, event.currentTarget);
                          else select(index, col);
                        }}
                        onDoubleClick={(event) => TEXT_MAX[key] && !isEditing && edit(index, col, event.currentTarget)}
                        onKeyDown={(event) => onCellKey(event, index, col)}
                      >
                        <div className={styles.inner}>
                          {inline ? (
                            <InlineInput
                              label={label}
                              initial={editing.draft}
                              max={TEXT_MAX[key]!}
                              onCommit={(value, by) => {
                                commit({ [key]: value.trim() });
                                const next = by && step(index, col, by);
                                if (next) select(next.line, next.col);
                              }}
                              onCancel={finish}
                            />
                          ) : (
                            <Value line={line} column={key} rowHeight={rowHeight} />
                          )}
                          <Status value={state} />
                          {failed && (
                            <button
                              type="button"
                              className={styles.retry}
                              aria-label={`${label} 다시 저장`}
                              title="다시 저장"
                              onClick={(event) => {
                                event.stopPropagation();
                                onRetry(stateKey);
                              }}
                            >
                              <Icon name="retry" size={14} />
                            </button>
                          )}
                        </div>
                        {(failed || notice) && !isEditing && (
                          <span className={cn(styles.tip, notice && styles.shown)} role={notice ? "status" : undefined}>
                            {failed ?? notice}
                          </span>
                        )}
                      </td>
                    );
                  })}
                  {first && (
                    <td rowSpan={span} className={styles.actions}>
                      <button type="button" className={styles.icon} aria-label={`${name} 상세 열기`} title="상세 열기" onClick={() => onOpen(exp.id)}>
                        <Icon name="chevron" size={16} />
                      </button>
                      <button
                        type="button"
                        className={styles.icon}
                        aria-label={`${name} 메뉴`}
                        title="역량 추가 · 복제 · 삭제"
                        aria-haspopup="dialog"
                        aria-expanded={menu?.expId === exp.id}
                        onClick={(event) => setMenu({ expId: exp.id, anchor: event.currentTarget })}
                      >
                        ⋯
                      </button>
                    </td>
                  )}
                </tr>
              );
            })}
          </tbody>
          {lines.length > 0 && (
            <tfoot>
              <tr>
                <td className={styles.number} aria-hidden="true">
                  <Icon name="plus" size={14} />
                </td>
                <td colSpan={COLUMNS.length + 1}>
                  <button type="button" className={styles.add} onClick={onAdd}>
                    새 행 추가
                  </button>
                </td>
              </tr>
            </tfoot>
          )}
        </table>
      </div>
      {editing?.anchor && editingLine && !TEXT_MAX[editing.column] && (
        <CellEditor
          key={`${editing.expId}:${editing.storyId}:${editing.column}`}
          line={editingLine}
          column={editing.column}
          anchor={editing.anchor}
          custom={custom}
          onChange={(value) => onChange(editingLine.exp.id, editing.column, patchOf(editingLine, editing.column, value), editingLine.story.id)}
          onCommit={commit}
          onCancel={finish}
        />
      )}
      {menu && (
        <Popover anchor={menu.anchor} label="행 메뉴" onClose={() => setMenu(null)}>
          <div className={styles.menu}>
            <button
              type="button"
              onClick={() => {
                setMenu(null);
                onAddStory(menu.expId);
              }}
            >
              역량 추가
            </button>
            <button
              type="button"
              onClick={() => {
                setMenu(null);
                onDuplicate(menu.expId);
              }}
            >
              복제
            </button>
            <button
              type="button"
              className={styles.danger}
              onClick={() => {
                setMenu(null);
                onRemove(menu.expId);
              }}
            >
              <Icon name="trash" size={16} /> 삭제
            </button>
          </div>
        </Popover>
      )}
    </div>
  );
}

function Value({ line: { exp, story }, column, rowHeight }: { line: Line; column: Column; rowHeight: RowHeight }) {
  switch (column) {
    case "type":
      return exp.type && <Chip size="sm">{ACTIVITY_LABEL[exp.type]}</Chip>;
    case "period":
      return <span className={cn(styles.text, !exp.startedOn && styles.muted)}>{formatPeriod(exp) ?? "기간 선택"}</span>;
    case "keywords": {
      if (story.keywords.length === 0) return <span className={styles.muted}>+ 키워드 선택</span>;
      const shown = rowHeight === "one" ? story.keywords.slice(0, KEYWORDS_SHOWN) : story.keywords;
      return (
        <span className={styles.keywordList}>
          {shown.map((keyword) => (
            <Chip key={keyword} size="sm" dashed={isCustomKeyword(keyword)}>
              {keyword}
            </Chip>
          ))}
          {story.keywords.length > shown.length && <span className={styles.more}>+{story.keywords.length - shown.length}</span>}
        </span>
      );
    }
    case "content":
    case "result":
      return <span className={styles.long}>{story[column]}</span>;
    default:
      return <span className={styles.text}>{exp[column]}</span>;
  }
}

function Status({ value }: { value: CellStatus | undefined }) {
  if (value === "saving")
    return (
      <span className={styles.saving} role="img" aria-label="저장 중">
        <Icon name="spinner" size={14} />
      </span>
    );
  if (value === "saved")
    return (
      <span className={styles.saved} role="img" aria-label="저장됨">
        <Icon name="tick" size={14} />
      </span>
    );
  return null;
}

type FormulaProps = { label: string; value: string; max?: number; multiline: boolean; onCommit: (value: string) => void; onDone: () => void };

/**
 * 수식 입력줄. 셀보다 넓어서 긴 글을 고치기 편하다. max가 없는 칸(구분·기간·키워드)은 보기만 하고 셀을 눌러 고른다.
 * Enter는 저장, Esc는 되돌린다. 여러 줄 칸은 Shift+Enter로 줄을 바꾼다.
 */
function FormulaInput({ label, value, max, multiline, onCommit, onDone }: FormulaProps) {
  const [draft, setDraft] = useState(value);
  // Enter·Esc로 셀에 포커스를 돌려줄 때 생기는 blur는 저장하지 않는다
  const skipBlur = useRef(false);
  const editable = max !== undefined;
  const save = () => {
    if (skipBlur.current) {
      skipBlur.current = false;
      return;
    }
    if (draft !== value) onCommit(draft);
  };
  return (
    <textarea
      className={styles.formulaInput}
      aria-label={`${label} 내용`}
      rows={1}
      value={editable ? draft : value}
      maxLength={max}
      readOnly={!editable}
      title={editable ? undefined : "셀을 눌러 고르세요"}
      onChange={(event) => setDraft(multiline ? event.target.value : event.target.value.replace(/\n/g, ""))}
      onBlur={save}
      onKeyDown={(event) => {
        if (!editable || event.nativeEvent.isComposing) return;
        if (event.key === "Enter" && !(multiline && event.shiftKey)) {
          event.preventDefault();
          save();
          skipBlur.current = true;
          onDone();
        } else if (event.key === "Escape") {
          event.preventDefault();
          setDraft(value);
          skipBlur.current = true;
          onDone();
        }
      }}
    />
  );
}

/** by는 Tab(1)·Shift+Tab(-1)으로 끝내 옆 칸으로 갈 때다 */
function InlineInput({ label, initial, max, onCommit, onCancel }: { label: string; initial: string; max: number; onCommit: (value: string, by?: number) => void; onCancel: () => void }) {
  const [value, setValue] = useState(initial);
  const done = useRef(false);
  const end = (run: () => void) => {
    if (done.current) return;
    done.current = true;
    run();
  };
  return (
    <input
      className={styles.input}
      aria-label={label}
      value={value}
      maxLength={max}
      autoFocus
      onFocus={(event) => event.currentTarget.setSelectionRange(value.length, value.length)}
      onChange={(event) => setValue(event.target.value)}
      onBlur={() => end(() => onCommit(value))}
      onKeyDown={(event) => {
        if (event.nativeEvent.isComposing) return;
        if (event.key === "Enter" || event.key === "Tab") {
          event.preventDefault();
          end(() => onCommit(value, event.key === "Tab" ? (event.shiftKey ? -1 : 1) : undefined));
        } else if (event.key === "Escape") {
          event.preventDefault();
          end(onCancel);
        }
      }}
    />
  );
}

type EditorProps = {
  line: Line;
  column: Column;
  anchor: HTMLElement;
  custom: string[];
  /** 팝오버를 닫지 않고 바로 저장한다(키워드) */
  onChange: (value: Partial<Story>) => void;
  onCommit: (value: Partial<Story> | Patch) => void;
  onCancel: () => void;
};

/** 바깥을 누르면 적은 내용을 저장하고, Esc는 취소한다. 역량 열은 그 줄의 역량 하나만 고친다 */
function CellEditor({ line: { exp, story }, column, anchor, custom, onChange, onCommit, onCancel }: EditorProps) {
  const [period, setPeriod] = useState({ startedOn: exp.startedOn, endedOn: exp.endedOn });
  const [long, setLong] = useState(isLong(column) ? story[column] : "");
  const periodProblem = periodError(period.startedOn, period.endedOn);

  if (column === "type") {
    const options = [null, ...ACTIVITY_TYPES];
    return (
      <Popover anchor={anchor} label="구분 고르기" onClose={onCancel}>
        <div
          className={styles.menu}
          onKeyDown={(event) => {
            if (event.key !== "ArrowDown" && event.key !== "ArrowUp") return;
            event.preventDefault();
            const buttons = [...event.currentTarget.querySelectorAll("button")];
            const at = buttons.indexOf(document.activeElement as HTMLButtonElement);
            buttons[(at + (event.key === "ArrowDown" ? 1 : -1) + buttons.length) % buttons.length]?.focus();
          }}
        >
          {options.map((type) => (
            <button key={type ?? "none"} type="button" aria-pressed={exp.type === type} autoFocus={exp.type === type} onClick={() => onCommit({ type })}>
              {type ? ACTIVITY_LABEL[type] : <span className={styles.muted}>선택 안 함</span>}
              {exp.type === type && <Icon name="tick" size={16} />}
            </button>
          ))}
        </div>
      </Popover>
    );
  }

  if (column === "period") {
    const close = (reason: CloseReason) => (reason === "outside" && !periodProblem ? onCommit(period) : onCancel());
    return (
      <Popover anchor={anchor} label="기간 고르기" onClose={close}>
        <div className={styles.editor}>
          <PeriodPicker value={period} onChange={setPeriod} />
          <div className={styles.editorFoot}>
            <button type="button" className={styles.link} onClick={() => onCommit({ startedOn: null, endedOn: null })}>
              기간 지우기
            </button>
            <Button className={styles.apply} disabled={Boolean(periodProblem)} onClick={() => onCommit(period)}>
              적용
            </Button>
          </div>
        </div>
      </Popover>
    );
  }

  if (column === "keywords") {
    return (
      <Popover anchor={anchor} label="키워드 고르기" onClose={onCancel}>
        <div className={styles.editor}>
          <KeywordPicker value={story.keywords} custom={custom} onChange={(keywords) => onChange({ keywords })} />
        </div>
      </Popover>
    );
  }

  const label = column === "content" ? "활동 내용" : "성과";
  const save = () => onCommit({ [column]: long.trim() });
  return (
    <Popover anchor={anchor} label={`${label} 적기`} onClose={(reason) => (reason === "outside" ? save() : onCancel())}>
      <div className={styles.editor}>
        <textarea
          className={styles.textarea}
          aria-label={label}
          rows={column === "content" ? 8 : 5}
          maxLength={LONG_MAX}
          placeholder={column === "content" ? "어떤 상황에서 무엇을 맡았고, 어떻게 행동했는지 적어요." : "숫자로 말할 수 있는 결과가 있으면 함께 적어요."}
          value={long}
          onChange={(event) => setLong(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === "Enter" && (event.ctrlKey || event.metaKey)) save();
          }}
        />
        <div className={styles.editorFoot}>
          <span className={styles.muted}>Ctrl+Enter 완료 · Esc 취소</span>
          <Button className={styles.apply} onClick={save}>
            완료
          </Button>
        </div>
      </div>
    </Popover>
  );
}
