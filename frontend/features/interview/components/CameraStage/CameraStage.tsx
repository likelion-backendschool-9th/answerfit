"use client";

import { useEffect, useRef, type ReactNode } from "react";
import { Icon } from "@/components/ui/Icon/Icon";
import { cn } from "@/lib/cn";
import styles from "./CameraStage.module.css";

type Props = { stream: MediaStream | null; dimmed?: boolean; className?: string; children?: ReactNode };

/** 내 카메라 화면. 카메라가 꺼져 있으면 카메라 꺼짐 아이콘을 그린다 */
export function CameraStage({ stream, dimmed, className, children }: Props) {
  const video = useRef<HTMLVideoElement>(null);

  useEffect(() => {
    if (video.current) video.current.srcObject = stream;
  }, [stream]);

  return (
    <div className={cn(styles.stage, !stream && styles.off, dimmed && styles.dimmed, className)}>
      <div className={styles.picture}>
        {stream ? <video ref={video} className={styles.video} autoPlay muted playsInline aria-label="내 카메라 화면" /> : <Icon name="cameraOff" size={40} />}
      </div>
      {children}
    </div>
  );
}
