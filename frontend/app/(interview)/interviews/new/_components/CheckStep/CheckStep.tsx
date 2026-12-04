"use client";

import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { CameraStage } from "@/features/interview/components/CameraStage/CameraStage";
import { sampleSpeechUrl, speak } from "@/features/interview/speech";
import type { SpeechSpeed, SpeechVoice } from "@/features/interview/types";
import { useCamera, type CameraStatus } from "@/features/interview/useCamera";
import { useGaze, type GazeSeen, type GazeStatus } from "@/features/interview/useGaze";
import { useMicLevels } from "@/features/interview/useMicLevels";
import { cn } from "@/lib/cn";
import { Section } from "../Section/Section";
import styles from "./CheckStep.module.css";

/** 마이크 막대의 칸 수 */
const CELLS = 20;
/** 이보다 크면 소리가 들어온 것으로 본다 */
const HEARD = 0.04;
const SAMPLE = "안녕하세요. 면접관 목소리가 잘 들리나요?";

/** 카메라 화면이 없을 때의 안내 */
const NO_CAMERA: Record<CameraStatus, string> = {
  pending: "브라우저가 물어보면 카메라와 마이크 사용을 허용해 주세요.",
  ready: "",
  denied: "카메라와 마이크 사용을 허용해 주세요. 주소창의 권한 설정에서 바꿀 수 있어요.",
  missing: "카메라나 마이크를 찾지 못했어요. 연결을 확인해 주세요.",
};

type Tone = "ok" | "warn" | "pending" | "bad";
type Check = { name: string; description: string; tone: Tone };

type Props = { voice: SpeechVoice; speed: SpeechSpeed; onReadyChange: (ready: boolean) => void };

export function CheckStep({ voice, speed, onReadyChange }: Props) {
  const { status, stream, cameraName, micName, retry } = useCamera();
  const levels = useMicLevels(stream, 3);
  const [heard, setHeard] = useState(false);
  const [speaking, setSpeaking] = useState(false);
  const stopSpeaking = useRef<() => void>(undefined);
  const ready = status === "ready";
  const level = levels.length === 0 ? 0 : levels.reduce((sum, value) => sum + value, 0) / levels.length;
  const guide = useRef<SVGSVGElement>(null);
  const gaze = useGaze(stream, ready, undefined, guide);
  const faceFound = ready && gaze.status === "ready" && gaze.seen !== "none" && gaze.inGuide;

  useEffect(() => {
    onReadyChange(ready);
  }, [ready, onReadyChange]);

  // 한 번이라도 소리가 들어오면 정상으로 본다
  if (level > HEARD && !heard) setHeard(true);

  useEffect(() => () => stopSpeaking.current?.(), []);

  function listen() {
    stopSpeaking.current?.();
    setSpeaking(true);
    stopSpeaking.current = speak(SAMPLE, () => setSpeaking(false), sampleSpeechUrl(voice, speed));
  }

  const blocked = status === "denied" || status === "missing";
  const checks: Check[] = [
    ready
      ? { name: "카메라 연결됨", description: cameraName || "카메라", tone: "ok" }
      : { name: blocked ? "카메라를 쓸 수 없어요" : "카메라 확인 중", description: blocked ? "권한과 연결을 확인해 주세요" : "잠시만 기다려 주세요", tone: blocked ? "bad" : "pending" },
    !ready
      ? { name: blocked ? "마이크를 쓸 수 없어요" : "마이크 확인 중", description: blocked ? "권한과 연결을 확인해 주세요" : "잠시만 기다려 주세요", tone: blocked ? "bad" : "pending" }
      : heard
        ? { name: "마이크 입력 정상", description: micName || "마이크", tone: "ok" }
        : { name: "마이크 연결됨", description: "말해 보세요 · 아래 막대가 움직이면 정상이에요", tone: "pending" },
    faceCheck(ready, gaze.status, gaze.seen, gaze.inGuide),
    gazeCheck(gaze.status),
  ];

  return (
    <Section title="시작 전에 카메라와 마이크를 확인할게요" description="영상은 분석에만 쓰이고, 시선 분석은 브라우저 안에서 처리돼요.">
      <div className={styles.layout}>
        {!stream ? (
          <div className={styles.noCamera} role={blocked ? "alert" : "status"}>
            <span className={styles.noCameraIcon}>
              <Icon name="cameraOff" size={28} />
            </span>
            <p className={styles.noCameraTitle}>{blocked ? "카메라가 인식되지 않아요" : "카메라를 확인하고 있어요"}</p>
            <p className={styles.noCameraText}>{NO_CAMERA[status]}</p>
            {blocked && (
              <Button variant="outline" className={styles.retry} onClick={retry}>
                다시 확인
              </Button>
            )}
          </div>
        ) : (
          <CameraStage stream={stream} className={styles.stage}>
            <svg ref={guide} className={styles.guide} viewBox="0 0 210 274" aria-hidden="true">
              <ellipse cx="105" cy="137" rx="103" ry="135" />
            </svg>
            {faceFound && (
              <p className={styles.face}>
                <span className={styles.faceIcon}>
                  <Icon name="check" size={20} />
                </span>
                얼굴이 가이드 안에 들어왔어요
              </p>
            )}
          </CameraStage>
        )}
        <section className={styles.card} aria-labelledby="checklist-title">
          <h3 id="checklist-title" className={styles.cardTitle}>
            체크리스트
          </h3>
          <ul className={styles.checks}>
            {checks.map(({ name, description, tone }) => (
              <li key={name} className={styles.check}>
                <span className={cn(styles.mark, styles[tone])} aria-hidden="true">
                  {tone === "ok" ? <Icon name="tick" size={14} /> : tone === "pending" ? null : "!"}
                </span>
                <span>
                  <span className={styles.name}>{name}</span>
                  <span className={styles.description}>{description}</span>
                </span>
              </li>
            ))}
          </ul>
          <div className={styles.meter} role="meter" aria-label="마이크 입력 크기" aria-valuemin={0} aria-valuemax={CELLS} aria-valuenow={Math.round(level * CELLS)}>
            {Array.from({ length: CELLS }, (_, i) => (
              <span key={i} className={i < Math.round(level * CELLS) ? styles.on : styles.off} />
            ))}
          </div>
          <Button variant="outline" className={styles.listen} onClick={listen}>
            {speaking ? "읽고 있어요" : "질문 음성 미리 듣기"}
          </Button>
        </section>
      </div>
    </Section>
  );
}

/** 얼굴 인식은 시작을 막지 않는다. 재지 못하면 시선 점수만 "측정 없음"이 된다 */
function faceCheck(ready: boolean, status: GazeStatus, seen: GazeSeen, inGuide: boolean): Check {
  if (status === "failed") return { name: "얼굴 인식을 쓸 수 없어요", description: "시선 점수 없이 면접을 볼 수 있어요", tone: "warn" };
  if (!ready || status === "loading") return { name: "얼굴 인식 준비 중", description: "잠시만 기다려 주세요", tone: "pending" };
  if (seen === "none") return { name: "얼굴을 찾고 있어요", description: "가이드 안에 얼굴을 맞춰 주세요", tone: "pending" };
  // 가이드 안에만 들어오면 통과다. 정면 응시는 면접 중 시선 점수로 잰다
  return inGuide
    ? { name: "얼굴 인식됨", description: "가이드 안에 얼굴이 들어왔어요", tone: "ok" }
    : { name: "얼굴이 가이드 밖에 있어요", description: "점선 안에 얼굴이 모두 들어오게 맞춰 주세요", tone: "pending" };
}

function gazeCheck(status: GazeStatus): Check {
  if (status === "failed") return { name: "시선 분석", description: "이 브라우저에서는 시선을 재지 못해요", tone: "pending" };
  if (status === "loading") return { name: "시선 분석", description: "준비 중이에요", tone: "pending" };
  return { name: "시선 분석", description: "답변하는 동안 정면을 본 시간을 재요", tone: "warn" };
}
