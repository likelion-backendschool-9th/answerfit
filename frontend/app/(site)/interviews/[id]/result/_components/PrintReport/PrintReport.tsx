import { duration, hasExperienceFit, mainItems, overallScore, rateScore, rateTime, startedLabel, summarize, timeNote, type InterviewResult } from "@/features/interview/result";
import { RECORD_LABEL, recordTypeLabel } from "@/features/interview/records";
import { MODE_LABEL } from "@/features/interview/setup";
import styles from "./PrintReport.module.css";

/** 인쇄(PDF로 저장)할 때만 보인다. 꼬리 질문까지 모든 질문을 담는다 */
export function PrintReport({ result }: { result: InterviewResult }) {
  const { items } = result;
  const summary = summarize(items);
  const followUps = items.length - mainItems(items).length;
  const score = overallScore(result);
  // 묶은 면접은 섹션마다 Q1부터 다시 세므로 유형을 앞에 붙인다
  const bundled = (result.sections?.length ?? 0) > 1;
  const labelOf = ({ label, type }: (typeof items)[number]) => (bundled ? `${RECORD_LABEL[type ?? result.type]} ${label}` : label);
  return (
    <div className={styles.report}>
      <h1>{result.title}</h1>
      <p>{[result.groupName, startedLabel(result.startedAt), recordTypeLabel(result), MODE_LABEL[result.mode], `질문 ${items.length - followUps}개 + 꼬리 질문 ${followUps}개`].filter(Boolean).join(" · ")}</p>
      <p>
        답변 평균 {score ?? "–"}점({rateScore(score).label}) · 시선 처리 평균 {summary.gaze ?? "–"}점({rateScore(summary.gaze).label}) · 답변 평균 시간 {duration(summary.seconds)}({rateTime(summary.seconds).label})
      </p>
      <table className={styles.table}>
        <thead>
          <tr>
            <th>질문</th>
            <th>종합</th>
            <th>정확도</th>
            <th>시선</th>
            <th>시간</th>
          </tr>
        </thead>
        <tbody>
          {items.map((item) => (
            <tr key={item.id}>
              <td>
                {labelOf(item)} {item.title}
              </td>
              <td>{item.score ?? "평가하지 못함"}</td>
              <td>{item.accuracy ?? "–"}</td>
              <td>{item.gaze ?? "–"}</td>
              <td>{duration(item.seconds)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {items.map((item) => (
        <section key={item.id} className={styles.item}>
          <h2>
            {labelOf(item)}. {item.text}
          </h2>
          <h3>내 답변</h3>
          <p>{item.transcript}</p>
          <h3>총평</h3>
          <p>{item.comment}</p>
          {item.keywordChecks.length > 0 && <p>핵심 키워드: {item.keywordChecks.map(({ keyword, said }) => `${said ? "✓" : "✗"} ${keyword}`).join(", ")}</p>}
          {hasExperienceFit(item.experienceFit) && (
            <p>
              경험 적합도: {[item.experienceFit.usedTitle && `답한 경험 ${item.experienceFit.usedTitle}`, item.experienceFit.recommendedTitle && `더 맞을 수 있는 경험 ${item.experienceFit.recommendedTitle}`, item.experienceFit.comment, item.experienceFit.mismatch && `등록한 내용과 다르게 말한 부분: ${item.experienceFit.mismatch}`].filter(Boolean).join(" · ")}
            </p>
          )}
          <p>심화 학습 키워드: {item.keywords.join(", ")}</p>
          <p>면접관 팁: {item.tip}</p>
          <p>
            전달 방식: {item.gazeNote} · {timeNote(item.seconds)}
          </p>
        </section>
      ))}
    </div>
  );
}
