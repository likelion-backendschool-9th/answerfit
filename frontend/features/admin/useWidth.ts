"use client";

import { useEffect, useRef, useState } from "react";

/**
 * 요소의 실제 폭(px)을 잰다. 그래프가 폭만 따라 늘고 높이는 그대로 있게 하려고 쓴다.
 * 재기 전(서버 렌더)에는 fallback을 돌려준다
 */
export function useWidth<T extends Element>(fallback: number) {
  const ref = useRef<T>(null);
  const [width, setWidth] = useState(fallback);
  useEffect(() => {
    const node = ref.current;
    if (!node) return;
    const observer = new ResizeObserver(([entry]) => setWidth(Math.round(entry.contentRect.width) || fallback));
    observer.observe(node);
    return () => observer.disconnect();
  }, [fallback]);
  return [ref, width] as const;
}
