"use client";

import { useEffect, useRef, type VideoHTMLAttributes } from "react";

type Props = Omit<VideoHTMLAttributes<HTMLVideoElement>, "autoPlay" | "loop" | "muted" | "playsInline">;

/**
 * 소리 없이 반복 재생하는 장식 영상. 동작 줄이기 설정이면 재생하지 않고 포스터만 보인다.
 * autoPlay 속성은 설정과 상관없이 재생되므로 쓰지 않고, 설정을 확인한 뒤 직접 재생한다
 */
export function LoopVideo(props: Props) {
  const ref = useRef<HTMLVideoElement>(null);

  useEffect(() => {
    const video = ref.current;
    if (!video) return;
    const reduce = window.matchMedia("(prefers-reduced-motion: reduce)");
    const sync = () => {
      if (reduce.matches) video.pause();
      else void video.play().catch(() => {});
    };
    sync();
    reduce.addEventListener("change", sync);
    return () => reduce.removeEventListener("change", sync);
  }, []);

  return <video ref={ref} {...props} muted loop playsInline />;
}
