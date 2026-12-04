"use client";

import { startTransition, useEffect, useEffectEvent, useRef, useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { Button } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { savePtMemoAction, selectPtArticleAction, startPtPresentationAction, submitAnswerAction } from "@/features/interview/actions";
import { CameraStage } from "@/features/interview/components/CameraStage/CameraStage";
import { MAX_MEMO_LENGTH, clockOffset, presentedSeconds, secondsLeft, selectedArticle, shouldStartPresentation } from "@/features/interview/pt";
import { uploadAnswerRecording } from "@/features/interview/recordings";
import { clock } from "@/features/interview/room";
import { MODE_LABEL } from "@/features/interview/setup";
import type { Interview, PtArticle, PtState } from "@/features/interview/types";
import { useCamera } from "@/features/interview/useCamera";
import { useGaze } from "@/features/interview/useGaze";
import { useRecorder } from "@/features/interview/useRecorder";
import { cn } from "@/lib/cn";
import { DeviceChips } from "../DeviceChips/DeviceChips";
import styles from "./PtRoom.module.css";

/** live: 준비·발표 중, sending: 발표를 올리고 질문을 만드는 중, failed: 다시 보낼 수 있다 */
type Step = "live" | "sending" | "failed";
const MEMO_SAVE_DELAY_MS = 800;
const ignoreSaved = () => {};
const dateOf = (iso: string) => new Date(iso).toLocaleDateString("ko-KR", { month: "long", day: "numeric", timeZone: "Asia/Seoul" });

/** 기사 고르기 → 준비(기사·메모) → 발표. 질의응답부터는 기존 면접실이 맡는다 */
export function PtRoom({ interview, initial }: { interview: Interview; initial: PtState }) {
  const router = useRouter();
  const [state, setState] = useState(initial);
  // 서버 시각으로 센다. 첫 화면은 서버가 그린 시각과 같아야 해서 서버 시각에서 시작한다
  const [now, setNow] = useState(() => Date.parse(initial.serverTime));
  const offset = useRef<number | null>(null);
  const [step, setStep] = useState<Step>("live");
  const [error, setError] = useState<string>();
  const [pending, setPending] = useState(false);
  // 메모는 발표를 마칠 때도 남아 있어야 해서 방이 들고 있는다. 메모 칸이 사라져도 저장 대기가 취소되지 않는다
  const [memo, setMemo] = useState(initial.memo ?? "");
  const [savedMemo, setSavedMemo] = useState(initial.memo ?? "");
  const [memoProblem, setMemoProblem] = useState<string>();
  const presentation = interview.questions[0];
  const presenting = state.phase === "presenting";
  const recording = presenting && step === "live";
  const { status, stream } = useCamera();
  const gaze = useGaze(stream, recording, presentation.id);
  useRecorder({ stream, interviewId: interview.id, questionId: presentation.id, state: recording ? "recording" : "stopped", onSaved: ignoreSaved });

  function apply(next: PtState) {
    offset.current = clockOffset(next, Date.now());
    setNow(Date.parse(next.serverTime));
    setState(next);
  }

  async function run(action: () => Promise<{ state: PtState } | { error: string }>) {
    setPending(true);
    setError(undefined);
    const result = await action().catch(() => ({ error: "요청을 처리하지 못했어요. 다시 시도해 주세요." }));
    setPending(false);
    if ("state" in result) apply(result.state);
    else setError(result.error);
  }

  const prepLeft = secondsLeft(state.prepEndsAt, 0, now);
  const presentLeft = secondsLeft(state.presentationEndsAt, 0, now);
  const start = () => run(() => startPtPresentationAction(interview.id));

  async function saveMemo(text: string) {
    const result = await savePtMemoAction(interview.id, text).catch(() => ({ error: "메모를 저장하지 못했어요." }));
    setMemoProblem(result.error);
    if (!result.error) setSavedMemo(text);
    return !result.error;
  }

  // 적는 동안 잠시 멈추면 저장한다. 발표를 마친 뒤에는 finish가 직접 저장한다
  const saveLater = useEffectEvent((text: string) => void saveMemo(text));
  useEffect(() => {
    if (step !== "live" || memo === savedMemo) return;
    const timer = setTimeout(() => saveLater(memo), MEMO_SAVE_DELAY_MS);
    return () => clearTimeout(timer);
  }, [step, memo, savedMemo]);

  // 서버가 올린 녹화로 발표를 글자로 바꾸고, 그 글로 질의응답 질문을 만든다
  async function finish() {
    setError(undefined);
    setStep("sending");
    try {
      // 저장 대기 중인 마지막 메모를 먼저 올린다. 질문 생성과 평가가 이 메모를 읽는다
      if (memo !== savedMemo && !(await saveMemo(memo))) throw new Error("메모를 저장하지 못했어요. 다시 시도해 주세요.");
      await uploadAnswerRecording(interview.id, presentation.id);
      const seconds = presentedSeconds(state, 0, now);
      const result = await submitAnswerAction({ interviewId: interview.id, questionId: presentation.id, seconds, gazeScore: gaze.score() });
      if (!result.ok) throw new Error(result.error);
      // 질의응답 질문이 붙은 면접을 다시 받아 기존 면접실로 넘어간다
      startTransition(() => router.refresh());
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "발표를 분석하지 못했어요. 다시 시도해 주세요.");
      setStep("failed");
    }
  }

  // 마감은 서버 시각으로 1초마다 확인한다. 준비가 끝나면 발표를 시작하고, 발표가 끝나면 올린다
  const tick = useEffectEvent((serverNow: number) => {
    setNow(serverNow);
    if (shouldStartPresentation(state, secondsLeft(state.prepEndsAt, 0, serverNow)) && !pending && !error) void start();
    if (recording && secondsLeft(state.presentationEndsAt, 0, serverNow) === 0) void finish();
  });
  useEffect(() => {
    offset.current ??= clockOffset(initial, Date.now());
    const timer = setInterval(() => tick(Date.now() + (offset.current ?? 0)), 1000);
    return () => clearInterval(timer);
  }, [initial]);

  const article = selectedArticle(state);
  const statusLabel = step !== "live" ? "발표 분석 중" : presenting ? (stream ? "발표 녹화 중" : "녹화 안 함") : "발표 준비 중";

  return (
    <div className={styles.room}>
      <CameraStage stream={stream} className={styles.stage} />
      <div className={styles.status}>
        <p className={styles.chip} role={step === "sending" ? "status" : undefined}>
          <span className={cn(styles.dot, recording && stream ? styles.red : styles.yellow)} /> {statusLabel}
        </p>
        <p className={styles.chip}>PT 면접 · {MODE_LABEL[interview.mode]}</p>
      </div>
      <DeviceChips status={status} gazeReady={gaze.status === "ready"} />
      <section className={styles.panel} aria-label={presenting ? "발표" : "발표 준비"}>
        <div className={styles.top}>
          <p className={styles.stepName}>{presenting ? "발표" : "발표 준비"}</p>
          <p className={styles.timer} aria-label={presenting ? "발표 남은 시간" : "준비 남은 시간"}>
            <Icon name="timer" size={20} /> {clock(presenting ? presentLeft : prepLeft)}
          </p>
        </div>
        {step !== "live" ? (
          <Sending failed={step === "failed"} error={error} onRetry={() => void finish()} />
        ) : article ? (
          <>
            <ArticleCard article={article} />
            <Memo memo={memo} saved={memo === savedMemo} problem={memoProblem} onChange={setMemo} />
            {error && <p className={styles.error} role="alert">{error}</p>}
            <div className={styles.bottom}>
              {presenting ? (
                <Button variant="light" onClick={() => void finish()}>
                  발표 마치기 <Icon name="arrow" size={20} />
                </Button>
              ) : (
                <Button variant="light" disabled={pending} onClick={start}>
                  발표 시작 <Icon name="arrow" size={20} />
                </Button>
              )}
            </div>
          </>
        ) : (
          <>
            <h1 className={styles.title}>발표할 기사를 하나 골라 주세요</h1>
            <p className={styles.help}>
              {prepLeft === 0 ? "준비 시간이 끝났어요. 기사를 고르면 바로 발표가 시작돼요." : "고른 뒤에는 바꿀 수 없어요. 준비 시간은 지금도 흐르고 있어요."}
            </p>
            <ul className={styles.articles}>
              {state.articles.map((item) => (
                <li key={item.id}>
                  <ArticleCard article={item}>
                    <Button variant="dark" disabled={pending} onClick={() => run(() => selectPtArticleAction(interview.id, item.id))}>
                      이 기사로 준비하기
                    </Button>
                  </ArticleCard>
                </li>
              ))}
            </ul>
            {error && <p className={styles.error} role="alert">{error}</p>}
            <div className={styles.bottom}>
              <Button variant="light" disabled>
                발표 시작
              </Button>
              <p className={styles.help}>기사를 골라 주세요</p>
            </div>
          </>
        )}
      </section>
    </div>
  );
}

function ArticleCard({ article, children }: { article: PtArticle; children?: ReactNode }) {
  return (
    <article className={styles.article}>
      <h2 className={styles.articleTitle}>{article.title}</h2>
      <p className={styles.meta}>
        {article.press} · {dateOf(article.publishedAt)}
      </p>
      <p className={styles.summary}>{article.summary}</p>
      <div className={styles.actions}>
        <a className={styles.link} href={article.url} target="_blank" rel="noopener noreferrer">
          원문 보기 <Icon name="link" size={16} />
        </a>
        {children}
      </div>
    </article>
  );
}

type MemoProps = { memo: string; saved: boolean; problem?: string; onChange: (memo: string) => void };

function Memo({ memo, saved, problem, onChange }: MemoProps) {
  const note = problem ?? (saved ? "저장됨" : "저장 중");
  return (
    <div className={styles.memo}>
      <label className={styles.memoLabel} htmlFor="pt-memo">
        메모 <span className={cn(styles.saved, problem && styles.bad)} role={problem ? "alert" : undefined}>{note}</span>
      </label>
      <textarea
        id="pt-memo"
        className={styles.textarea}
        value={memo}
        maxLength={MAX_MEMO_LENGTH}
        placeholder="핵심 주장, 근거, 적용 방안을 정리해 보세요. 발표 중에도 볼 수 있어요."
        onChange={(event) => onChange(event.target.value)}
      />
    </div>
  );
}

function Sending({ failed, error, onRetry }: { failed: boolean; error?: string; onRetry: () => void }) {
  return (
    <div className={styles.sending}>
      <p className={styles.sendingTitle} role={failed ? "alert" : "status"}>
        <Icon name={failed ? "error" : "spinner"} size={20} />
        {failed ? "발표를 분석하지 못했어요" : "발표를 분석해 질문을 만들고 있어요"}
      </p>
      <p className={styles.help}>{failed ? error : "잠시 뒤 질의응답이 시작돼요. 이 화면을 닫지 마세요."}</p>
      {failed && (
        <div className={styles.bottom}>
          <Button variant="light" onClick={onRetry}>
            다시 시도 <Icon name="retry" size={20} />
          </Button>
        </div>
      )}
    </div>
  );
}
