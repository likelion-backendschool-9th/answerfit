"use client";
import { useEffect } from "react";
import { useRouter } from "next/navigation";

/** 서버가 처리 중인 동안만 목록의 상태를 다시 읽는다. 중단된 작업은 재시도 버튼으로 복구한다. */
export function useAnalysisRefresh(active: boolean) {
  const router = useRouter();
  useEffect(() => {
    if (!active) return;
    const timer = setInterval(() => router.refresh(), 3000);
    return () => clearInterval(timer);
  }, [active, router]);
}
