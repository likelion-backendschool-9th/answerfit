"use client";

import { useEffect, useRef } from "react";
import { beginRecording, failRecording, saveAnswerAudio, saveRecording, uploadRecording } from "./recordings";
import { captureWav, type WavCapture } from "./wav";

type Options = { stream: MediaStream | null; interviewId: string; questionId: string; state: "recording" | "paused" | "stopped"; onSaved: (questionId: string) => void };

/** 질문마다 녹화 하나를 만든다. 멈추면 이어서 녹화하고, 끝나면 저장한다 */
export function useRecorder({ stream, interviewId, questionId, state, onSaved }: Options) {
  const recorder = useRef<MediaRecorder | null>(null);
  const audio = useRef<WavCapture | null>(null);

  useEffect(() => {
    const current = recorder.current;
    if (state === "recording" && stream && !current && typeof MediaRecorder !== "undefined") {
      const created = new MediaRecorder(stream, { videoBitsPerSecond: 1500000, audioBitsPerSecond: 64000 });
      beginRecording(interviewId, questionId);
      created.onerror = () => failRecording(interviewId, questionId);
      const chunks: Blob[] = [];
      // 글자로 바꿀 소리는 영상과 따로 WAV로 녹음한다. 열지 못하면 서버가 영상으로 바꾼다
      const wav = captureWav(stream);
      audio.current = wav;
      created.ondataavailable = ({ data }) => data.size > 0 && chunks.push(data);
      created.onstop = async () => {
        const recorded = await wav?.stop().catch(() => null);
        if (recorded) saveAnswerAudio(interviewId, questionId, recorded);
        saveRecording(interviewId, questionId, new Blob(chunks, { type: created.mimeType }));
        onSaved(questionId);
        // 실패한 업로드는 종료 화면에서 재시도한다. 로컬 원본은 유지한다.
        void uploadRecording(interviewId, questionId).catch(() => {});
      };
      created.start(1000);
      recorder.current = created;
    } else if (current && state === "recording" && current.state === "paused") {
      current.resume();
      audio.current?.resume();
    } else if (current && state === "paused" && current.state === "recording") {
      current.pause();
      audio.current?.pause();
    }
    else if (current && state === "stopped") {
      if (current.state !== "inactive") current.stop();
      recorder.current = null;
    }
  }, [stream, interviewId, questionId, state, onSaved]);

  // 중간에 나가면 저장하지 않고 버린다
  useEffect(
    () => () => {
      const current = recorder.current;
      if (!current) return;
      current.onstop = null;
      if (current.state !== "inactive") current.stop();
      recorder.current = null;
      void audio.current?.stop().catch(() => {});
      audio.current = null;
    },
    [],
  );
}
