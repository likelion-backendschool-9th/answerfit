export const ANALYSIS_TIMEOUT_MS = 180_000;
export type AnalysisRun = { id: string; startedAt: string | null | undefined };
export const analysisRunKey = ({ id, startedAt }: AnalysisRun) => `${id}:${startedAt ?? ""}`;

/** 서버의 작업 시작 시각을 기준으로 멈춘다. 화면 갱신이나 재방문으로 대기 시간을 연장하지 않는다. */
export function watchAnalysis(runs: AnalysisRun[], refresh: () => void, expired: (keys: string[]) => void) {
  const tick = (poll: boolean) => {
    const now = Date.now();
    const ended = runs.filter(({ startedAt }) => {
      const started = Date.parse(startedAt ?? "");
      return !Number.isFinite(started) || now - started >= ANALYSIS_TIMEOUT_MS;
    });
    expired(ended.map(analysisRunKey));
    if (poll) refresh();
    if (ended.length === runs.length) clearInterval(timer);
  };
  const timer = setInterval(() => tick(true), 3000);
  const initial = setTimeout(() => tick(false), 0);
  return () => { clearInterval(timer); clearTimeout(initial); };
}
