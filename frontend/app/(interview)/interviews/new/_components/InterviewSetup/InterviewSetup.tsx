"use client";

import { useEffect, useRef, useState, useTransition } from "react";
import { Button } from "@/components/ui/Button/Button";
import { StepBar } from "@/components/ui/StepBar/StepBar";
import { startInterviewAction } from "@/features/interview/actions";
import { hasPersonality, sectionsNeedDocuments, setupError } from "@/features/interview/setup";
import type { DocumentGroup, InterviewSetup as Setup } from "@/features/interview/types";
import type { Usage } from "@/features/member/types";
import { CheckStep } from "../CheckStep/CheckStep";
import { InfoStep } from "../InfoStep/InfoStep";
import styles from "./InterviewSetup.module.css";

type Props = { initial: Setup; groups: DocumentGroup[]; today: string; usage: Usage };

/**
 * Next.js(cacheComponents)는 떠난 화면을 Activity로 숨겨 두고 돌아오면 state를 그대로 보인다.
 * 숨겨질 때 effect가 정리되므로 그때 key를 바꿔, 다시 들어오면 처음 설정부터 시작한다
 */
export function InterviewSetup(props: Props) {
  const [visit, setVisit] = useState(0);
  useEffect(() => () => setVisit((count) => count + 1), []);
  return <SetupForm key={visit} {...props} />;
}

function SetupForm({ initial, groups, today, usage }: Props) {
  const used = usage.remaining !== null && usage.remaining <= 0;
  const [step, setStep] = useState<1 | 2>(1);
  const [setup, setSetup] = useState(initial);
  const [error, setError] = useState<string>();
  const [devicesReady, setDevicesReady] = useState(false);
  const [pending, startTransition] = useTransition();
  const title = useRef<HTMLHeadingElement>(null);
  const body = useRef<HTMLDivElement>(null);
  const shownStep = useRef(step);

  useEffect(() => {
    if (shownStep.current === step) return;
    shownStep.current = step;
    title.current?.focus({ preventScroll: true });
    if (step === 1) return window.scrollTo(0, 0);
    // 환경 점검은 카메라 화면이 한눈에 보이게 가운데로 내린다
    const smooth = !window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    body.current?.scrollIntoView({ block: "center", behavior: smooth ? "smooth" : "auto" });
  }, [step]);

  // 서류는 경험·인성 면접에서만, 핵심가치는 인성 면접에서만 쓴다. 영상 보관 기간은 모든 유형에 쓴다
  const effective: Setup = {
    ...setup,
    groupId: sectionsNeedDocuments(setup.sections) ? setup.groupId : null,
    coreValues: hasPersonality(setup.sections) ? setup.coreValues : [],
  };

  function goNext() {
    const problem = setupError(effective, groups, today);
    setError(problem);
    if (!problem) setStep(2);
  }

  function start() {
    setError(undefined);
    startTransition(async () => {
      const result = await startInterviewAction(effective);
      if (result) setError(result.error);
    });
  }

  function goBack() {
    setError(undefined);
    setDevicesReady(false);
    setStep(1);
  }

  return (
    <div className={styles.content}>
      <h1 className={styles.title} ref={title} tabIndex={-1}>
        모의 면접 준비
      </h1>
      <p className={styles.description}>두 단계만 확인하면 바로 시작해요.</p>
      <p className={used ? styles.usageOut : styles.usage} role="status">
        {usage.remaining === null
          ? "면접 횟수 제한 없이 볼 수 있어요."
          : used
            ? `면접을 더 볼 수 없어요. 계정당 ${usage.interviewLimit}회까지 볼 수 있어요. 더 보려면 관리자에게 문의해 주세요.`
            : `남은 면접 ${usage.remaining}회 (계정당 ${usage.interviewLimit}회)`}
      </p>
      <div className={styles.steps}>
        <StepBar steps={["면접 정보", "환경 점검"]} current={step} />
      </div>
      <div ref={body}>
        {step === 1 ? <InfoStep setup={setup} groups={groups} today={today} onChange={setSetup} /> : <CheckStep voice={setup.voice} speed={setup.speed} onReadyChange={setDevicesReady} />}
      </div>
      <div className={styles.actions}>
        <p className={styles.error} role="alert">
          {error}
        </p>
        {step === 1 ? (
          <Button className={styles.primary} onClick={goNext}>
            다음 · 환경 점검
          </Button>
        ) : (
          <>
            <Button variant="outline" className={styles.secondary} onClick={goBack} disabled={pending}>
              이전 단계
            </Button>
            <Button className={styles.primary} onClick={start} disabled={pending || !devicesReady || used}>
              {pending ? "준비 중" : "면접 시작하기"}
            </Button>
          </>
        )}
      </div>
    </div>
  );
}
