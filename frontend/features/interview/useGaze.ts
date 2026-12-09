"use client";

import { useEffect, useRef, useState, type RefObject } from "react";
import type { FaceLandmarker } from "@mediapipe/tasks-vision";
import { addMiss, addSample, EMPTY_TALLY, faceInGuide, facesFront, GAZE, gazeScore, headAngles, type GazeSample } from "./gaze";

// 패키지 버전과 맞춰야 한다. package.json의 @mediapipe/tasks-vision 버전을 올리면 함께 올린다(테스트가 확인한다).
export const WASM_URL = "https://cdn.jsdelivr.net/npm/@mediapipe/tasks-vision@1.2.3/wasm";
const MODEL_URL = "https://storage.googleapis.com/mediapipe-models/face_landmarker/face_landmarker/float16/1/face_landmarker.task";
const EYE_LOOK = /^eyeLook(In|Out|Up|Down)(Left|Right)$/;

export type GazeStatus = "loading" | "ready" | "failed";
/** 마지막으로 본 얼굴 상태 */
export type GazeSeen = "none" | "face" | "front";

let loading: Promise<FaceLandmarker> | null = null;

/** 모델은 한 번만 받아 면접 준비 화면과 면접실이 함께 쓴다. 실패하면 다음 화면에서 다시 시도한다 */
function landmarker() {
  loading ??= import("@mediapipe/tasks-vision")
    .then(async ({ FaceLandmarker, FilesetResolver }) =>
      FaceLandmarker.createFromOptions(await FilesetResolver.forVisionTasks(WASM_URL), {
        // 녹화 인코딩과 GPU를 다투지 않도록 CPU로 돌린다. 초당 5번이라 충분하다
        baseOptions: { modelAssetPath: MODEL_URL, delegate: "CPU" },
        runningMode: "VIDEO",
        numFaces: 1,
        outputFaceBlendshapes: true,
        outputFacialTransformationMatrixes: true,
      }),
    )
    .catch((error) => {
      loading = null;
      throw error;
    });
  return loading;
}

function sampleOf(model: FaceLandmarker, video: HTMLVideoElement) {
  const result = model.detectForVideo(video, performance.now());
  const matrix = result.facialTransformationMatrixes[0];
  const points = result.faceLandmarks[0] ?? [];
  if (!matrix) return { sample: null, points };
  const eyeLook = Math.max(0, ...(result.faceBlendshapes[0]?.categories ?? []).filter((c) => EYE_LOOK.test(c.categoryName)).map((c) => c.score));
  return { sample: { ...headAngles(matrix.data), eyeLook }, points };
}

/** 가이드(카메라 화면 바로 안의 SVG) 안에 얼굴이 들어왔는지 본다 */
function inGuideOf(guide: Element, video: HTMLVideoElement, points: readonly { x: number; y: number }[]) {
  const stage = guide.parentElement?.getBoundingClientRect();
  if (!stage) return false;
  const shape = (guide.querySelector("ellipse") ?? guide).getBoundingClientRect();
  const ellipse = { cx: shape.left - stage.left + shape.width / 2, cy: shape.top - stage.top + shape.height / 2, rx: shape.width / 2, ry: shape.height / 2 };
  return faceInGuide(points, { width: video.videoWidth, height: video.videoHeight }, stage, ellipse);
}

/**
 * 카메라 화면에서 정면 응시를 잰다(#92). active일 때만 확인하고 그동안의 횟수를 모은다.
 * key(문항 ID)가 바뀌면 처음부터 센다. 얼굴 영상과 좌표는 브라우저 밖으로 보내지 않는다.
 * guide를 주면 그 가이드 안에 얼굴이 들어왔는지도 본다(inGuide).
 */
export function useGaze(stream: MediaStream | null, active: boolean, key?: string, guide?: RefObject<Element | null>) {
  const [status, setStatus] = useState<GazeStatus>("loading");
  const [seen, setSeen] = useState<GazeSeen>("none");
  const [inGuide, setInGuide] = useState(false);
  const tally = useRef(EMPTY_TALLY);

  useEffect(() => {
    let left = false;
    landmarker().then(
      () => !left && setStatus("ready"),
      () => !left && setStatus("failed"),
    );
    return () => {
      left = true;
    };
  }, []);

  useEffect(() => {
    tally.current = EMPTY_TALLY;
  }, [key]);

  useEffect(() => {
    if (!stream || !active || status !== "ready" || stream.getVideoTracks().length === 0) return;
    const video = document.createElement("video");
    video.muted = true;
    video.playsInline = true;
    video.srcObject = stream;
    void video.play().catch(() => undefined);
    let model: FaceLandmarker | null = null;
    void landmarker().then((loaded) => (model = loaded));
    const timer = setInterval(() => {
      if (!model || video.readyState < HTMLMediaElement.HAVE_CURRENT_DATA) return;
      let sample: GazeSample;
      let points: readonly { x: number; y: number }[];
      try {
        ({ sample, points } = sampleOf(model, video));
      } catch {
        // 한두 장면은 넘긴다. 연달아 못 읽으면 이 문항은 측정 없음으로 두고 실패로 보인다
        tally.current = addMiss(tally.current);
        if (tally.current.broken) setStatus("failed");
        return;
      }
      tally.current = addSample(tally.current, sample);
      setSeen(sample === null ? "none" : facesFront(sample) ? "front" : "face");
      if (guide?.current) setInGuide(inGuideOf(guide.current, video, points));
    }, GAZE.sampleMs);
    return () => {
      clearInterval(timer);
      video.pause();
      video.srcObject = null;
    };
  }, [stream, active, status, guide]);

  /** 지금 문항의 시선 점수. 재지 못했으면 null */
  const score = () => gazeScore(tally.current);
  return { status, seen, inGuide, score };
}
