"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";

/**
 * 감싼 목록이 화면에 충분히 들어오면 data-play="true"를 한 번 단다. CSS가 이 값을 보고 애니메이션을 처음부터 한 번 재생한다.
 * 스크롤 연동 애니메이션과 달리 시간 순서(준비 → 말하기 → 피드백)대로 이어 보여 주기 위해서다.
 */
export function PlayOnView({ className, children }: { className?: string; children: ReactNode }) {
  const ref = useRef<HTMLOListElement>(null);
  const [play, setPlay] = useState(false);

  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (!entry.isIntersecting) return;
        setPlay(true);
        observer.disconnect();
      },
      { threshold: 0.5 },
    );
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  return (
    <ol ref={ref} className={className} data-play={play}>
      {children}
    </ol>
  );
}
