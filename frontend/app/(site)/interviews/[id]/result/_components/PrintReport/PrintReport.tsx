import Image from "next/image";
import { Wordmark } from "@/app/_components/Wordmark/Wordmark";
import { duration, hasExperienceFit, mainItems, overallScore, rateFit, rateScore, rateTime, startedLabel, summarize, timeNote, type InterviewResult, type Rating } from "@/features/interview/result";
import { RECORD_LABEL, recordTypeLabel } from "@/features/interview/records";
import { COMPANY_LABEL, MODE_LABEL } from "@/features/interview/setup";
import { cn } from "@/lib/cn";
import styles from "./PrintReport.module.css";

/** 점수·시간 평가를 색으로 보여 준다 */
function Grade({ rating }: { rating: Rating }) {
  return <span className={cn(styles.grade, styles[rating.tone])}>{rating.label}</span>;
}

/** 인쇄(PDF로 저장)할 때만 보이는 결과 보고서. 꼬리 질문까지 모든 질문을 담는다 */
export function PrintReport({ result }: { result: InterviewResult }) {
  const { items } = result;
  const summary = summarize(items);
  const followUps = items.length - mainItems(items).length;
  const score = overallScore(result);
  // 묶은 면접은 섹션마다 Q1부터 다시 세므로 유형을 앞에 붙인다
  const bundled = (result.sections?.length ?? 0) > 1;
  const labelOf = ({ label, type }: (typeof items)[number]) => (bundled ? `${RECORD_LABEL[type ?? result.type]} ${label}` : label);
  const info: [string, string][] = [
    ["면접 일시", startedLabel(result.startedAt)],
    ["면접 유형", recordTypeLabel(result)],
    ["진행 방식", MODE_LABEL[result.mode]],
    ["문항 수", `질문 ${items.length - followUps}개 · 꼬리 질문 ${followUps}개`],
    ...(result.company ? ([["기업 구분", COMPANY_LABEL[result.company]]] as [string, string][]) : []),
    ...(result.groupName ? ([["서류 그룹", result.groupName]] as [string, string][]) : []),
  ];
  const metrics = [
    { name: "종합 점수", value: score === null ? "–" : String(score), unit: "/ 100", rating: rateScore(score) },
    { name: "시선 처리 평균", value: summary.gaze === null ? "–" : String(summary.gaze), unit: "/ 100", rating: rateScore(summary.gaze) },
    { name: "답변 평균 시간", value: duration(summary.seconds), unit: "/ 문항", rating: rateTime(summary.seconds) },
  ];

  return (
    <div className={styles.report}>
      <header className={styles.masthead}>
        <span className={styles.brand}>
          <Image src="/brand/logo-light.png" alt="" width={30} height={30} />
          <Wordmark className={styles.wordmark} />
        </span>
        <span className={styles.kind}>AI 모의 면접 결과 보고서</span>
      </header>

      <section className={styles.cover} aria-label="면접 정보">
        <p className={styles.eyebrow}>INTERVIEW REPORT</p>
        <h1 className={styles.title}>{result.title}</h1>
        <dl className={styles.info}>
          {info.map(([name, value]) => (
            <div key={name}>
              <dt>{name}</dt>
              <dd>{value}</dd>
            </div>
          ))}
        </dl>
      </section>

      <h2 className={styles.heading}>
        <span>01</span> 결과 요약
      </h2>
      <div className={styles.metrics}>
        {metrics.map(({ name, value, unit, rating }) => (
          <div key={name} className={styles.metric}>
            <p className={styles.metricName}>{name}</p>
            <p className={styles.metricValue}>
              <strong>{value}</strong> {unit}
            </p>
            <Grade rating={rating} />
          </div>
        ))}
      </div>
      <p className={styles.scale}>점수 기준 · 80점 이상 우수 · 60~79점 준수 · 60점 미만 노력 필요 · 권장 답변 시간 1분~2분 30초</p>

      <h2 className={styles.heading}>
        <span>02</span> 문항별 점수
      </h2>
      <table className={styles.table}>
        <thead>
          <tr>
            <th>문항</th>
            <th>질문</th>
            <th>종합</th>
            <th>정확도</th>
            <th>시선</th>
            <th>시간</th>
          </tr>
        </thead>
        <tbody>
          {items.map((item) => (
            <tr key={item.id} className={item.parentId ? styles.followRow : undefined}>
              <td className={styles.label}>{labelOf(item)}</td>
              <td>{item.title}</td>
              <td>
                <strong>{item.score ?? "–"}</strong> <Grade rating={rateScore(item.score)} />
              </td>
              <td>{item.accuracy ?? "–"}</td>
              <td>{item.gaze ?? "–"}</td>
              <td>{duration(item.seconds)}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <h2 className={cn(styles.heading, styles.detailHeading)}>
        <span>03</span> 문항별 상세 피드백
      </h2>
      {items.map((item) => {
        const fit = hasExperienceFit(item.experienceFit) ? item.experienceFit : null;
        const fitRating = fit ? rateFit(fit.level) : null;
        return (
          <section key={item.id} className={styles.item}>
            <div className={styles.itemHead}>
              <span className={styles.itemLabel}>{labelOf(item)}</span>
              <h3 className={styles.question}>{item.text}</h3>
              <span className={styles.itemScore}>
                <strong>{item.score ?? "–"}</strong> / 100
              </span>
            </div>
            <dl className={styles.itemScores}>
              <div>
                <dt>정확도</dt>
                <dd>{item.accuracy ?? "–"}</dd>
              </div>
              <div>
                <dt>시선</dt>
                <dd>{item.gaze ?? "–"}</dd>
              </div>
              <div>
                <dt>답변 시간</dt>
                <dd>{duration(item.seconds)}</dd>
              </div>
            </dl>

            <h4 className={styles.block}>내 답변</h4>
            <blockquote className={styles.transcript}>{item.transcript}</blockquote>

            <h4 className={styles.block}>총평</h4>
            <p className={styles.text}>{item.comment}</p>

            {item.keywordChecks.length > 0 && (
              <>
                <h4 className={styles.block}>핵심 키워드</h4>
                <ul className={styles.chips}>
                  {item.keywordChecks.map(({ keyword, said }) => (
                    <li key={keyword} className={said ? styles.said : styles.missed}>
                      {said ? "✓" : "✗"} {keyword}
                    </li>
                  ))}
                </ul>
              </>
            )}

            {fit && (
              <>
                <h4 className={styles.block}>경험 적합도 {fitRating && <Grade rating={fitRating} />}</h4>
                <dl className={styles.fit}>
                  {fit.usedTitle && (
                    <div>
                      <dt>답한 경험</dt>
                      <dd>{fit.usedTitle}</dd>
                    </div>
                  )}
                  {fit.recommendedTitle && (
                    <div>
                      <dt>더 맞을 수 있는 경험</dt>
                      <dd>{fit.recommendedTitle}</dd>
                    </div>
                  )}
                </dl>
                {fit.comment && <p className={styles.text}>{fit.comment}</p>}
                {fit.mismatch && <p className={styles.note}>등록한 내용과 다르게 말한 부분 · {fit.mismatch}</p>}
              </>
            )}

            {item.keywords.length > 0 && (
              <>
                <h4 className={styles.block}>심화 학습 키워드</h4>
                <ul className={styles.chips}>
                  {item.keywords.map((keyword) => (
                    <li key={keyword}>{keyword}</li>
                  ))}
                </ul>
              </>
            )}

            <div className={styles.tip}>
              <p className={styles.tipTitle}>면접관 팁</p>
              <p>{item.tip}</p>
            </div>
            <p className={styles.delivery}>
              전달 방식 · {item.gazeNote} · {timeNote(item.seconds)}
            </p>
          </section>
        );
      })}

      <footer className={styles.colophon}>
        이 보고서는 ANSWERFIT AI가 답변 내용과 시선, 답변 시간을 분석해 만들었어요. 음성 인식 결과는 일부 단어가 실제와 다를 수 있어요.
      </footer>
    </div>
  );
}
