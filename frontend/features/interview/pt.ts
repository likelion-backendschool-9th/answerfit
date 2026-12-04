import type { PtState } from "./types";

/** 발표 제한 시간(초). 백엔드 InterviewPt.PRESENTATION과 같다 */
export const PRESENTATION_SECONDS = 360;
/** 백엔드 InterviewPt.MAX_MEMO_LENGTH와 같다 */
export const MAX_MEMO_LENGTH = 5000;

/** 서버 시각 - 내 시각(ms). 내 시계가 틀려도 서버가 정한 마감으로 센다 */
export const clockOffset = (state: Pick<PtState, "serverTime">, receivedAt: number) => Date.parse(state.serverTime) - receivedAt;

/** 마감까지 남은 초. 지났거나 마감이 없으면 0 */
export function secondsLeft(endsAt: string | null, offset: number, now: number) {
  if (!endsAt) return 0;
  return Math.max(0, Math.ceil((Date.parse(endsAt) - (now + offset)) / 1000));
}

/** 발표한 시간(초). 발표 마감에서 거꾸로 센다 */
export const presentedSeconds = (state: Pick<PtState, "presentationEndsAt">, offset: number, now: number) =>
  PRESENTATION_SECONDS - secondsLeft(state.presentationEndsAt, offset, now);

/** 준비 시간이 끝났고 기사를 골랐으면 발표를 시작한다. 고르지 않았으면 고를 때 서버가 시작한다 */
export const shouldStartPresentation = (state: PtState, left: number) =>
  state.phase === "preparing" && left === 0 && state.selectedArticleId !== null;

export const selectedArticle = ({ articles, selectedArticleId }: Pick<PtState, "articles" | "selectedArticleId">) =>
  articles.find(({ id }) => id === selectedArticleId) ?? null;
