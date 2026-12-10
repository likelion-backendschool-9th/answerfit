import Image from "next/image";
import type { ReactNode } from "react";
import { Wordmark } from "@/app/_components/Wordmark/Wordmark";
import { Markdown } from "@/components/ui/Markdown/Markdown";
import { duration, hasExperienceFit, mainItems, overallScore, rateFit, rateScore, rateTime, startedLabel, summarize, timeNote, type InterviewResult, type Rating, type ResultItem } from "@/features/interview/result";
import { RECORD_LABEL, recordTypeLabel } from "@/features/interview/records";
import { COMPANY_LABEL, MODE_LABEL } from "@/features/interview/setup";
import { cn } from "@/lib/cn";
import styles from "./PrintReport.module.css";

/** 점수·시간 평가를 색으로 보여 준다 */
function Grade({ rating }: { rating: Rating }) {
  return <span className={cn(styles.grade, styles[rating.tone])}>{rating.label}</span>;
}

/** 0~100 점수를 둥근 막대로 그린다 */
function Ring({ score, size }: { score: number | null; size: "lg" | "md" }) {
  const around = 2 * Math.PI * 42;
  return (
    <span className={cn(styles.ring, styles[size])}>
      <svg viewBox="0 0 100 100" aria-hidden="true">
        <circle className={styles.ringTrack} cx="50" cy="50" r="42" />
        <circle className={cn(styles.ringValue, styles[rateScore(score).tone])} cx="50" cy="50" r="42" strokeDasharray={`${(around * (score ?? 0)) / 100} ${around}`} />
      </svg>
      <span className={styles.ringText}>
        <strong>{score ?? "–"}</strong>
        <span>/ 100</span>
      </span>
    </span>
  );
}

/** 점수 이름 · 막대 · 값 한 줄 */
function Bar({ name, value, rating, label }: { name: string; value: number | null; rating: Rating; label?: string }) {
  return (
    <div className={styles.bar}>
      <span className={styles.barName}>{name}</span>
      <span className={styles.barTrack}>
        <span className={cn(styles.barValue, styles[rating.tone])} style={{ width: `${Math.min(value ?? 0, 100)}%` }} />
      </span>
      <span className={styles.barNumber}>{label ?? value ?? "–"}</span>
      <Grade rating={rating} />
    </div>
  );
}

/** 표지가 아닌 쪽의 머리말과 꼬리말. 쪽 번호는 직접 세어 어느 브라우저에서도 나오게 한다 */
function Sheet({ number, total, section, title, children }: { number: number; total: number; section: string; title: string; children: ReactNode }) {
  return (
    <section className={styles.sheet}>
      <header className={styles.sheetHead}>
        <span className={styles.sheetBrand}>
          <Image src="/brand/logo-light.png" alt="" width={18} height={18} />
          <Wordmark className={styles.sheetWordmark} />
        </span>
        <span className={styles.sheetSection}>{section}</span>
      </header>
      <div className={styles.sheetBody}>{children}</div>
      <footer className={styles.sheetFoot}>
        <span>{title} · AI 모의 면접 결과 보고서</span>
        <span>
          {number} / {total}
        </span>
      </footer>
    </section>
  );
}

/** 점수가 있는 문항 중 가장 높은·낮은 문항 */
function extremes(items: ResultItem[]) {
  const scored = items.filter((item): item is ResultItem & { score: number } => item.score !== null);
  if (scored.length === 0) return null;
  const sorted = [...scored].sort((a, b) => b.score - a.score);
  return { best: sorted[0], worst: sorted[sorted.length - 1] };
}

/**
 * 인쇄(PDF로 저장)할 때만 보이는 결과 보고서. A4 한 장씩 그린다.
 * 1쪽 표지, 2쪽 종합 평가, 그 뒤로 꼬리 질문까지 한 쪽에 한 문항씩 담는다
 */
export function PrintReport({ result }: { result: InterviewResult }) {
  const { items } = result;
  const summary = summarize(items);
  const followUps = items.length - mainItems(items).length;
  const score = overallScore(result);
  const total = items.length + 2;
  const best = extremes(items);
  // 묶은 면접은 섹션마다 Q1부터 다시 세므로 유형을 앞에 붙인다
  const bundled = (result.sections?.length ?? 0) > 1;
  const labelOf = ({ label, type }: ResultItem) => (bundled ? `${RECORD_LABEL[type ?? result.type]} ${label}` : label);
  const info: [string, string][] = [
    ["면접 일시", startedLabel(result.startedAt)],
    ["면접 유형", recordTypeLabel(result)],
    ["진행 방식", MODE_LABEL[result.mode]],
    ["문항 수", `질문 ${items.length - followUps}개 · 꼬리 질문 ${followUps}개`],
    ...(result.company ? ([["기업 구분", COMPANY_LABEL[result.company]]] as [string, string][]) : []),
    ...(result.groupName ? ([["서류 그룹", result.groupName]] as [string, string][]) : []),
  ];

  return (
    <div className={styles.report}>
      {/* 1쪽: 표지 */}
      <section className={cn(styles.sheet, styles.cover)}>
        <div className={styles.coverTop}>
          <span className={styles.coverBrand}>
            <Image src="/brand/logo-dark.png" alt="" width={34} height={34} />
            <Wordmark tone="dark" className={styles.coverWordmark} />
          </span>
          <p className={styles.coverEyebrow}>AI MOCK INTERVIEW REPORT</p>
          <h1 className={styles.coverTitle}>면접 결과 보고서</h1>
          <p className={styles.coverName}>{result.title}</p>
        </div>
        <div className={styles.coverBody}>
          <div className={styles.coverScore}>
            <Ring score={score} size="lg" />
            <div>
              <p className={styles.coverScoreName}>종합 점수</p>
              <p className={styles.coverScoreGrade}>
                <Grade rating={rateScore(score)} />
              </p>
              <p className={styles.coverScoreNote}>문항 {items.length}개의 답변 내용 · 시선 · 답변 시간을 함께 평가했어요.</p>
            </div>
          </div>
          <dl className={styles.coverInfo}>
            {info.map(([name, value]) => (
              <div key={name}>
                <dt>{name}</dt>
                <dd>{value}</dd>
              </div>
            ))}
          </dl>
        </div>
        <footer className={styles.coverFoot}>
          <span>ANSWERFIT · 말로 답하는 AI 모의 면접</span>
          <span>이 보고서는 본인만 볼 수 있는 면접 기록으로 만들었어요.</span>
        </footer>
      </section>

      {/* 2쪽: 종합 평가 */}
      <Sheet number={2} total={total} section="종합 평가" title={result.title}>
        <h2 className={styles.pageTitle}>
          <span>01</span> 종합 평가
        </h2>
        <div className={styles.overview}>
          <Ring score={score} size="md" />
          <div className={styles.bars}>
            <Bar name="답변 평균" value={summary.score} rating={rateScore(summary.score)} />
            <Bar name="시선 처리" value={summary.gaze} rating={rateScore(summary.gaze)} />
            <Bar name="답변 시간" value={summary.seconds === null ? null : Math.round((summary.seconds / 180) * 100)} label={duration(summary.seconds)} rating={rateTime(summary.seconds)} />
          </div>
        </div>
        <p className={styles.scale}>점수 기준 80점 이상 우수 · 60~79점 준수 · 60점 미만 노력 필요 · 권장 답변 시간 1분~2분 30초</p>

        {best && (
          <div className={styles.highlights}>
            <div className={cn(styles.highlight, styles.good)}>
              <p className={styles.highlightName}>가장 잘한 문항</p>
              <p className={styles.highlightQuestion}>
                <strong>{labelOf(best.best)}</strong> {best.best.title}
              </p>
              <p className={styles.highlightScore}>{best.best.score}점</p>
            </div>
            <div className={cn(styles.highlight, styles.bad)}>
              <p className={styles.highlightName}>보완이 필요한 문항</p>
              <p className={styles.highlightQuestion}>
                <strong>{labelOf(best.worst)}</strong> {best.worst.title}
              </p>
              <p className={styles.highlightScore}>{best.worst.score}점</p>
            </div>
          </div>
        )}

        <h2 className={styles.pageTitle}>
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
              <th>쪽</th>
            </tr>
          </thead>
          <tbody>
            {items.map((item, index) => (
              <tr key={item.id} className={item.parentId ? styles.followRow : undefined}>
                <td className={styles.label}>{labelOf(item)}</td>
                <td>{item.title}</td>
                <td>
                  <strong>{item.score ?? "–"}</strong> <Grade rating={rateScore(item.score)} />
                </td>
                <td>{item.accuracy ?? "–"}</td>
                <td>{item.gaze ?? "–"}</td>
                <td>{duration(item.seconds)}</td>
                <td className={styles.pageRef}>{index + 3}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </Sheet>

      {/* 3쪽부터: 한 쪽에 한 문항 */}
      {items.map((item, index) => {
        const fit = hasExperienceFit(item.experienceFit) ? item.experienceFit : null;
        const fitRating = fit ? rateFit(fit.level) : null;
        const parent = item.parentId ? items.find(({ id }) => id === item.parentId) : null;
        return (
          <Sheet key={item.id} number={index + 3} total={total} section="문항별 피드백" title={result.title}>
            <div className={styles.questionHead}>
              <span className={styles.questionLabel}>{labelOf(item)}</span>
              <span className={styles.questionMeta}>
                {item.category}
                {parent && ` · ${labelOf(parent)}의 꼬리 질문`}
              </span>
            </div>
            <h2 className={styles.question}>{item.text}</h2>

            <div className={styles.scorePanel}>
              <Ring score={item.score} size="md" />
              <div className={styles.bars}>
                <Bar name="답변 정확도" value={item.accuracy} rating={rateScore(item.accuracy)} />
                <Bar name="시선 처리" value={item.gaze} rating={rateScore(item.gaze)} />
                <Bar name="답변 시간" value={item.seconds === null ? null : Math.round((item.seconds / 180) * 100)} label={duration(item.seconds)} rating={rateTime(item.seconds)} />
              </div>
            </div>

            <h3 className={styles.blockTitle}>내 답변</h3>
            <blockquote className={styles.transcript}>{item.transcript}</blockquote>

            <h3 className={styles.blockTitle}>AI 피드백</h3>
            <dl className={styles.feedback}>
              <div>
                <dt>총평</dt>
                <dd>
                  <Markdown>{item.comment}</Markdown>
                </dd>
              </div>
              {item.keywordChecks.length > 0 && (
                <div>
                  <dt>핵심 키워드</dt>
                  <dd>
                    <ul className={styles.chips}>
                      {item.keywordChecks.map(({ keyword, said }) => (
                        <li key={keyword} className={said ? styles.said : styles.missed}>
                          {said ? "✓" : "✗"} {keyword}
                        </li>
                      ))}
                    </ul>
                  </dd>
                </div>
              )}
              {fit && (
                <div>
                  <dt>경험 적합도</dt>
                  <dd>
                    {fitRating && <Grade rating={fitRating} />}
                    <span className={cn(styles.fitLine, styles.fitPair)}>
                      {fit.usedTitle && <span>답한 경험 · {fit.usedTitle}</span>}
                      {fit.recommendedTitle && <span>더 맞을 수 있는 경험 · {fit.recommendedTitle}</span>}
                    </span>
                    {fit.comment && <span className={styles.fitText}>{fit.comment}</span>}
                    {fit.mismatch && <span className={styles.note}>등록한 내용과 다르게 말한 부분 · {fit.mismatch}</span>}
                  </dd>
                </div>
              )}
              {item.keywords.length > 0 && (
                <div>
                  <dt>심화 학습</dt>
                  <dd>
                    <ul className={styles.chips}>
                      {item.keywords.map((keyword) => (
                        <li key={keyword}>{keyword}</li>
                      ))}
                    </ul>
                  </dd>
                </div>
              )}
              <div>
                <dt>전달 방식</dt>
                <dd>
                  {item.gazeNote}
                  <span className={styles.fitLine}>{timeNote(item.seconds)}</span>
                </dd>
              </div>
            </dl>

            <div className={styles.tip}>
              <p className={styles.tipTitle}>면접관 팁</p>
              <p>{item.tip}</p>
            </div>
          </Sheet>
        );
      })}
    </div>
  );
}
