"use client";

import { startTransition, useEffect, useEffectEvent, useReducer, useState } from "react";
import { useRouter } from "next/navigation";
import { PATHS } from "@/app/_lib/paths";
import { Button } from "@/components/ui/Button/Button";
import { finishInterviewAction, submitAnswerAction } from "@/features/interview/actions";
import { CameraStage } from "@/features/interview/components/CameraStage/CameraStage";
import { discardRecordings, recordingUrl, uploadAnswerRecording, uploadRecordings } from "@/features/interview/recordings";
import { initRoom, roomReducer, sectionOf, type Phase } from "@/features/interview/room";
import { MODE_LABEL, TYPE_LABEL } from "@/features/interview/setup";
import { questionSpeechUrl, speak } from "@/features/interview/speech";
import type { Interview } from "@/features/interview/types";
import { useCamera } from "@/features/interview/useCamera";
import { useGaze } from "@/features/interview/useGaze";
import { useMicLevels } from "@/features/interview/useMicLevels";
import { useRecorder } from "@/features/interview/useRecorder";
import { cn } from "@/lib/cn";
import { LEVEL_BARS } from "../AnswerMeter/AnswerMeter";
import { DeviceChips } from "../DeviceChips/DeviceChips";
import { PauseDialog } from "../PauseDialog/PauseDialog";
import { RoomPanel } from "../RoomPanel/RoomPanel";
import styles from "./InterviewRoom.module.css";

/** 녹화를 이어 갈지 정한다. 다시 듣기와 일시 정지는 잠시 멈춤이고, 답변이 끝나면 저장한다 */
function recorderState(phase: Phase, paused: boolean) {
  if (phase === "answering" && !paused) return "recording";
  return phase === "answering" || phase === "listening" ? "paused" : "stopped";
}

export function InterviewRoom({ interview }: { interview: Interview }) {
  const router = useRouter();
  const [state, dispatch] = useReducer(roomReducer, interview, initRoom);
  const { phase, paused, question } = state;
  const { status, stream } = useCamera();
  const recording = phase === "answering" && !paused;
  const levels = useMicLevels(stream, LEVEL_BARS, recording);
  // 답변하는 동안만 재고, 일시 정지와 질문 듣기는 빼고 센다
  const gaze = useGaze(stream, recording, question.id);
  const [savedId, setSavedId] = useState<string>();
  useRecorder({ stream, interviewId: interview.id, questionId: question.id, state: recorderState(phase, paused), onSaved: setSavedId });
  const analyzing = phase === "analyzing";
  // 녹화는 답변이 끝난 조금 뒤에 저장된다
  const replay = analyzing && savedId === question.id ? recordingUrl(interview.id, question.id) : null;

  useEffect(() => {
    const timer = setInterval(() => dispatch({ type: "tick" }), 1000);
    return () => clearInterval(timer);
  }, []);

  // 질문을 읽고, 다 읽으면 바로 녹음을 시작한다. 멈췄다가 이어 하면 처음부터 다시 읽는다
  useEffect(() => {
    if (phase !== "listening" || paused) return;
    return speak(question.text, () => dispatch({ type: "startAnswer" }), questionSpeechUrl(interview.id, question.id));
  }, [phase, paused, question, interview.id]);

  const analyze = useEffectEvent(async (isCurrent: () => boolean) => {
    // 서버가 올린 녹화로 답을 글자로 바꾸므로, 올리지 못하면 답을 보내지 않고 다시 시도하게 한다
    try {
      await uploadAnswerRecording(interview.id, question.id);
    } catch (error) {
      if (isCurrent()) dispatch({ type: "failed", error: error instanceof Error ? error.message : "영상을 저장하지 못했어요. 다시 시도해 주세요." });
      return;
    }
    const result = await submitAnswerAction({ interviewId: interview.id, questionId: question.id, seconds: state.answerSeconds, gazeScore: gaze.score() }).catch(() => ({
      ok: false as const,
      error: "분석하지 못했어요. 다시 시도해 주세요.",
    }));
    if (isCurrent()) dispatch(result.ok ? { type: "analyzed", followUp: result.followUp } : { type: "failed", error: result.error });
  });

  useEffect(() => {
    if (phase !== "analyzing") return;
    let current = true;
    void analyze(() => current);
    return () => {
      current = false;
    };
  }, [phase]);

  const [finishError, setFinishError] = useState<string>();
  async function finish() {
    setFinishError(undefined);
    try { await uploadRecordings(interview.id); }
    catch (error) { setFinishError(error instanceof Error ? error.message : "영상 저장에 실패했어요."); return; }
    const result = await finishInterviewAction(interview.id).catch(() => ({ error: "면접을 마치지 못했어요." }));
    if (result) setFinishError(result.error);
  }
  const finishAutomatically = useEffectEvent(finish);

  useEffect(() => {
    if (phase === "finished") startTransition(() => finishAutomatically());
  }, [phase]);

  async function quit() {
    try { await discardRecordings(interview.id); router.replace(PATHS.home); }
    catch (error) { setFinishError(error instanceof Error ? error.message : "영상을 정리하지 못했어요."); }
  }

  const statusLabel = analyzing ? "답변 분석 중" : paused || phase === "choosing" ? "녹화 일시 중지" : phase === "answering" ? (stream ? "녹화 중" : "녹화 안 함") : "질문 듣는 중";
  const dotStyle = recording && stream ? styles.red : phase === "listening" && !paused ? styles.gray : styles.yellow;

  return (
    <div className={styles.room}>
      <CameraStage stream={stream} dimmed={phase === "choosing"} className={styles.stage} />
      {replay && <video key={replay} ref={playReplay} className={styles.replay} src={replay} loop playsInline aria-label="내 답변 영상" />}
      <div className={styles.status}>
        <p className={styles.chip} role={analyzing ? "status" : undefined}>
          <span className={cn(styles.dot, dotStyle)} /> {statusLabel}
        </p>
        <p className={styles.chip}>
          {TYPE_LABEL[sectionOf(state).type]} · {MODE_LABEL[interview.mode]}
        </p>
      </div>
      <DeviceChips status={status} gazeReady={gaze.status === "ready"} />
      <div className={styles.panel} inert={analyzing || phase === "finished"}>
        <RoomPanel state={state} levels={levels} dispatch={dispatch} />
      </div>
      {finishError && (
        <div className={styles.failed} role="alert">
          <p>{finishError}</p>
          {phase === "finished" && <Button variant="light" onClick={() => startTransition(() => finish())}>저장 다시 시도</Button>}
          <Button variant="light" onClick={quit}>
            홈으로 가기
          </Button>
        </div>
      )}
      <PauseDialog open={paused} state={state} onResume={() => dispatch({ type: "resume" })} onQuit={quit} />
    </div>
  );
}

/** 답변을 끝내며 누른 버튼 덕에 소리와 함께 재생된다. 그래도 브라우저가 막으면 소리 없이 재생한다 */
function playReplay(video: HTMLVideoElement | null) {
  if (!video) return;
  video.play().catch(() => {
    video.muted = true;
    void video.play().catch(() => {});
  });
}
