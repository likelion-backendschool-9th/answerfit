"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { recordingUrl } from "@/features/interview/recordings";
import { daysUntil, mainItems, overallScore, rateScore, scoreAverageLabel, startedLabel, totalDuration, type InterviewResult } from "@/features/interview/result";
import { recordTypeLabel } from "@/features/interview/records";
import { MODE_LABEL } from "@/features/interview/setup";
import { cn } from "@/lib/cn";
import { ScoreRing } from "../ScoreRing/ScoreRing";
import { SectionLabel } from "../SectionLabel/SectionLabel";
import { TitleEditor } from "../TitleEditor/TitleEditor";
import styles from "./ResultHeader.module.css";

/** 브라우저는 문서 제목을 PDF 파일 이름으로 쓴다. 인쇄 창이 열려 있는 동안만 보고서 이름으로 바꾼다 */
function printReport(title: string) {
  const previous = document.title;
  document.title = `ANSWERFIT 면접 결과 보고서 - ${title}`;
  window.print();
  document.title = previous;
}

function deleteNotice(deleteAfter: string | null, today: string) {
  if (deleteAfter === null) return "녹화 영상 보관 기간 미정";
  const days = daysUntil(deleteAfter, today);
  if (days < 0) return "녹화 영상이 삭제됐어요";
  return `녹화 영상 ${deleteAfter.slice(5).replace("-", ".")} 자동 삭제 ${days === 0 ? "D-DAY" : `D-${days}`}`;
}

export function ResultHeader({ result, today }: { result: InterviewResult; today: string }) {
  const [notice, setNotice] = useState("");
  const { items } = result;
  const followUps = items.length - mainItems(items).length;
  const score = overallScore(result);
  const rating = rateScore(score);
  const total = items.reduce((sum, { seconds }) => sum + (seconds ?? 0), 0);

  function downloadAll() {
    const found = items.flatMap(({ id, label, videoAvailable }) => {
      const url = videoAvailable === false ? null : recordingUrl(result.id, id, videoAvailable);
      return url ? [{ url, label }] : [];
    });
    setNotice(found.length === 0 ? "내려받을 영상이 없거나 보관 기간이 지났어요." : `영상 ${found.length}개를 내려받아요.`);
    for (const { url, label } of found) {
      const link = document.createElement("a");
      link.href = url;
      link.download = `${result.title} ${label}.webm`;
      link.click();
    }
  }

  const chips = [
    result.groupName,
    recordTypeLabel(result),
    MODE_LABEL[result.mode],
    `질문 ${items.length}개${followUps > 0 ? ` (꼬리 질문 ${followUps}개 포함)` : ""}`,
    startedLabel(result.startedAt),
    `총 ${totalDuration(total)}`,
  ].filter((chip) => chip !== null);

  return (
    <header className={styles.header}>
      <div className={styles.info}>
        <SectionLabel number="01">면접 정보</SectionLabel>
        <TitleEditor id={result.id} title={result.title} />
        <ul className={styles.chips}>
          {chips.map((chip) => (
            <li key={chip} className={styles.chip}>
              {chip}
            </li>
          ))}
        </ul>
        <div className={styles.buttons}>
          <Button variant="outline" className={styles.button} onClick={() => printReport(result.title)}>
            PDF로 저장
          </Button>
          <Button variant="outline" className={styles.button} onClick={downloadAll}>
            영상 모두 내려받기
          </Button>
          <p className={styles.delete}>
            <Icon name="trash" size={16} /> {deleteNotice(result.deleteAfter, today)}
          </p>
        </div>
        <p className={styles.notice} role="status">
          {notice}
        </p>
      </div>
      <div className={styles.total}>
        <ScoreRing score={score} large />
        <div>
          <p className={styles.totalName}>종합 점수</p>
          <p className={cn(styles.rating, styles[rating.tone])}>{rating.label}</p>
          <p className={styles.totalNote}>{scoreAverageLabel(result)} · 80점 이상이면 우수</p>
        </div>
      </div>
    </header>
  );
}
