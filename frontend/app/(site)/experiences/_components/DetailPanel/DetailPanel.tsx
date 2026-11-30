"use client";

import { useEffect, useRef, useState } from "react";
import type { Experience } from "@/features/experience/types";
import { resizeByKey, startResize } from "../../_lib/drag";
import { ExperienceForm } from "../ExperienceForm/ExperienceForm";
import styles from "./DetailPanel.module.css";

/** 패널 폭(px). 왼쪽 끝을 끌어 넓힌다. 닫았다 열어도 마지막 폭을 쓴다 */
const PANEL_WIDTH = 600;
const PANEL_MIN = 400;
/** 화면 왼쪽에 이만큼은 남겨 표가 보이게 한다 */
const PANEL_GAP = 48;

type Props = { experience: Experience | null; custom: string[]; onSave: (experience: Experience) => Promise<{ error?: string }>; onClose: () => void };

/** 행 메뉴의 "상세 열기"로 오른쪽에서 열린다. experience가 null이면 닫혀 있다 */
export function DetailPanel({ experience, custom, onSave, onClose }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [width, setWidth] = useState(PANEL_WIDTH);
  const pressedBackdrop = useRef(false);
  const open = experience !== null;
  const max = () => Math.max(PANEL_MIN, window.innerWidth - PANEL_GAP);

  useEffect(() => {
    const element = dialog.current;
    if (!element || !open) return;
    element.showModal();
    return () => element.close();
  }, [open]);

  return (
    <dialog
      ref={dialog}
      className={styles.panel}
      style={{ width: `min(${width}px, 100%)` }}
      aria-label="경험 상세"
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      // 어두운 바탕(::backdrop)을 누르면 닫는다. 바탕을 누르면 dialog 자신이 눌린다.
      // 폭 손잡이를 끌다 바탕에서 놓아도 닫히지 않게, 누르기 시작한 곳도 바탕이어야 한다
      onPointerDown={(event) => {
        pressedBackdrop.current = event.target === event.currentTarget;
      }}
      onClick={(event) => {
        if (pressedBackdrop.current && event.target === event.currentTarget) onClose();
      }}
    >
      {experience && (
        <>
          <span
            role="separator"
            aria-orientation="vertical"
            aria-label="패널 폭"
            aria-valuenow={width}
            tabIndex={0}
            title="끌어서 폭 조절 · 두 번 누르면 처음 폭"
            className={styles.resizer}
            onPointerDown={(event) => startResize(event, width, "left", PANEL_MIN, max(), setWidth)}
            onKeyDown={(event) => resizeByKey(event, width, "left", PANEL_MIN, max(), setWidth)}
            onDoubleClick={() => setWidth(PANEL_WIDTH)}
          />
          {/* 제목과 저장 표시는 폼이 그린다. 고칠 때마다 저장하고, 닫기는 바탕을 누르거나 Esc, 좁은 화면은 닫기 버튼 */}
          <ExperienceForm key={experience.id} experience={experience} custom={custom} onSave={onSave} onClose={onClose} />
        </>
      )}
    </dialog>
  );
}
