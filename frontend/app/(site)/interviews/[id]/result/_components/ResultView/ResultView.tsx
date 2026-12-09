"use client";

import { addTransitionType, startTransition, useRef, useState } from "react";
import Link from "next/link";
import { PATHS } from "@/app/_lib/paths";
import { ButtonLink } from "@/components/ui/Button/Button";
import { itemsOf, mainItems, rateScore, type InterviewResult } from "@/features/interview/result";
import { RECORD_LABEL } from "@/features/interview/records";
import { needsDocuments } from "@/features/interview/setup";
import type { RecordType } from "@/features/interview/types";
import { cn } from "@/lib/cn";
import type { RelatedQuestions } from "@/features/question/types";
import { GlanceCards } from "../GlanceCards/GlanceCards";
import { QuestionDetail } from "../QuestionDetail/QuestionDetail";
import { QuestionPager } from "../QuestionPager/QuestionPager";
import { ResultHeader } from "../ResultHeader/ResultHeader";
import styles from "./ResultView.module.css";

type Props = { result: InterviewResult; today: string; likedIds: string[]; related: RelatedQuestions };

export function ResultView({ result, today, likedIds, related }: Props) {
  // 묶은 면접은 섹션 탭으로 한 유형씩 보여 준다
  const sections = result.sections && result.sections.length > 1 ? result.sections : [];
  const [section, setSection] = useState<RecordType | null>(sections[0]?.type ?? null);
  const items = itemsOf(result, section);
  const [selectedId, setSelectedId] = useState(items[0].id);
  const detail = useRef<HTMLDivElement>(null);
  const selected = items.find(({ id }) => id === selectedId) ?? items[0];
  const indexOf = (id: string) => items.findIndex((item) => item.id === id);

  function select(id: string) {
    if (id === selected.id) return;
    const type = indexOf(id) > indexOf(selected.id) ? "result-next" : "result-previous";
    startTransition(() => {
      addTransitionType(type);
      setSelectedId(id);
    });
  }

  function chooseSection(type: RecordType) {
    setSection(type);
    setSelectedId(itemsOf(result, type)[0]?.id ?? selectedId);
  }

  /**
   * 꼬리 질문 카드에서 고르면 상세 맨 위로 올린 뒤 넘긴다.
   * 스크롤과 넘김이 겹치면 이전·새 내용이 위아래로 어긋난 채 겹쳐 보여서, 스크롤이 끝난 뒤에 넘긴다.
   */
  function showDetail(id: string) {
    const target = detail.current;
    if (!target || target.getBoundingClientRect().top >= 0) return select(id);
    const smooth = !window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    target.scrollIntoView({ behavior: smooth ? "smooth" : "auto", block: "start" });
    if (!smooth) return select(id);
    let moved = false;
    const go = () => {
      if (moved) return;
      moved = true;
      window.removeEventListener("scrollend", go);
      select(id);
    };
    window.addEventListener("scrollend", go);
    // scrollend를 모르는 브라우저와 스크롤할 거리가 없는 경우
    setTimeout(go, 700);
  }

  // shortcut: 묶은 면접도 첫 유형으로만 다시 연습한다. 준비 화면이 섹션을 주소로 받게 되면 함께 넘긴다
  const again = new URLSearchParams({ mode: result.mode, type: result.type, count: String(mainItems(itemsOf(result, result.type)).length) });
  if (result.company) again.set("company", result.company);
  if (result.groupId) again.set("group", result.groupId);

  return (
    <div className={styles.page}>
      <div className={styles.content}>
        <nav aria-label="현재 위치" className={styles.crumb}>
          {/* 헤더 메뉴와 같은 종류를 달아 밑줄만 미끄러지고 본문은 겹치지 않게 한다(globals.css의 nav-menu) */}
          <Link href={PATHS.newInterview} transitionTypes={["nav-menu"]}>모의 면접</Link> › <span aria-current="page">면접 결과</span>
        </nav>
        <section className={styles.card} aria-label="면접 정보와 요약">
          <ResultHeader result={result} today={today} />
          {sections.length > 0 && (
            <div className={styles.sections} role="group" aria-label="섹션">
              {sections.map(({ type, score }, index) => (
                <button key={type} type="button" className={cn(styles.section, type === section && styles.current)} aria-pressed={type === section} onClick={() => chooseSection(type)}>
                  <span>
                    {index + 1}. {RECORD_LABEL[type]}
                  </span>
                  <span className={styles.sectionScore}>{score === null ? "평가 전" : `${score}점 · ${rateScore(score).label}`}</span>
                </button>
              ))}
            </div>
          )}
          <GlanceCards key={section} items={items} />
        </section>
        <div className={styles.detail} ref={detail}>
          <QuestionPager items={items} currentId={selected.id} onSelect={select} />
          <QuestionDetail key={selected.id} interviewId={result.id} items={items} item={selected} liked={(likedIds.includes(selected.id) || likedIds.includes(`${result.id}/${selected.id}`))} related={related} onSelect={showDetail} />
        </div>
        <div className={styles.buttons}>
          <ButtonLink href={PATHS.my} variant="outline" className={styles.my}>
            마이페이지로 가기
          </ButtonLink>
          <ButtonLink href={`${PATHS.newInterview}?${again}`} className={styles.again}>
            {needsDocuments(result.type) ? "같은 서류로 다시 연습하기" : "같은 설정으로 다시 연습하기"}
          </ButtonLink>
        </div>
      </div>
    </div>
  );
}
