"use client";
import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import type { DocumentGroup } from "@/features/interview/types";
import { analysisRunKey, watchAnalysis } from "./analysis-refresh";

type Group = Pick<DocumentGroup, "id" | "analyzing" | "analysisStartedAt">;

/** 시작 시각의 상한까지만 목록을 조회하고 만료된 그룹의 재시도를 허용한다. */
export function useAnalysisRefresh(groups: Group[]) {
  const router = useRouter();
  const [expired, setExpired] = useState<string[]>([]);
  useEffect(() => {
    const runs = groups.filter(group => group.analyzing).map(group => ({ id: group.id, startedAt: group.analysisStartedAt }));
    if (runs.length === 0) return;
    return watchAnalysis(runs, () => router.refresh(), keys => {
      setExpired(current => current.join("|") === keys.join("|") ? current : keys);
    });
  }, [groups, router]);
  return new Set(groups.filter(group => group.analyzing && expired.includes(analysisRunKey({ id: group.id, startedAt: group.analysisStartedAt }))).map(group => group.id));
}
