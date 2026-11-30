"use client";

import { useState } from "react";
import { FilterChips } from "@/components/ui/FilterChips/FilterChips";
import { myKeywords, KEYWORD_GROUPS, KEYWORD_MAX, KEYWORDS_MAX } from "@/features/experience/rules";
import styles from "./KeywordPicker.module.css";

/** 고를 때마다 바로 바뀐다. custom은 다른 경험에서 만든 내 키워드다 */
export function KeywordPicker({ value, custom, onChange }: { value: string[]; custom: string[]; onChange: (keywords: string[]) => void }) {
  const [draft, setDraft] = useState("");
  const full = value.length >= KEYWORDS_MAX;
  const groups: [string, readonly string[]][] = [...Object.entries(KEYWORD_GROUPS), ["내 키워드", myKeywords([...custom, ...value])]];

  function toggle(keyword: string) {
    if (value.includes(keyword)) onChange(value.filter((item) => item !== keyword));
    else if (!full) onChange([...value, keyword]);
  }

  function add() {
    const keyword = draft.trim().slice(0, KEYWORD_MAX);
    if (keyword && !value.includes(keyword) && !full) onChange([...value, keyword]);
    setDraft("");
  }

  return (
    <div className={styles.picker}>
      {groups.map(([name, keywords]) =>
        keywords.length > 0 ? (
          <div key={name}>
            <p className={styles.group}>{name}</p>
            <FilterChips label={`${name} 키워드`} chips={keywords.map((keyword) => ({ label: keyword, current: value.includes(keyword), onSelect: () => toggle(keyword) }))} />
          </div>
        ) : null,
      )}
      <div className={styles.add}>
        <input
          className={styles.input}
          aria-label="새 키워드"
          placeholder={full ? `키워드는 ${KEYWORDS_MAX}개까지 달 수 있어요` : "새 키워드 만들기"}
          value={draft}
          maxLength={KEYWORD_MAX}
          disabled={full}
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={(event) => {
            if (event.key !== "Enter" || event.nativeEvent.isComposing) return;
            event.preventDefault();
            add();
          }}
        />
        <button type="button" className={styles.button} disabled={full || !draft.trim()} onClick={add}>
          추가
        </button>
      </div>
    </div>
  );
}
