import type { PtArticle, PtArtifact, PtState } from "./types";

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

/** 이보다 짧게 마치려 하면 한 번 묻는다. "발표 시작"과 "발표 마치기"가 같은 자리라 시작하자마자 잘못 누르기 쉽다 */
export const MIN_PRESENTATION_SECONDS = 30;
export const isShortPresentation = (seconds: number) => seconds < MIN_PRESENTATION_SECONDS;

/** 준비 시간이 끝났고 기사를 골랐으면 발표를 시작한다. 고르지 않았으면 고를 때 서버가 시작한다 */
export const shouldStartPresentation = (state: PtState, left: number) =>
  state.phase === "preparing" && left === 0 && state.selectedArticleId !== null;

export const selectedArticle = ({ articles, selectedArticleId }: Pick<PtState, "articles" | "selectedArticleId">) =>
  articles.find(({ id }) => id === selectedArticleId) ?? null;

/** 공기업 NCS 발표과제인지. 사기업 기사는 taskId가 없다 */
export const isTask = (article: Pick<PtArticle, "taskId">) => Boolean(article.taskId);

/** 화면에서 후보를 부르는 말. 후보가 과제면 "과제", 기사면 "기사" */
export const candidateNoun = (articles: Pick<PtArticle, "taskId">[]) => (articles.some(isTask) ? "과제" : "기사");

const ARTIFACT_NOTE: Record<Exclude<PtArtifact, "none">, string> = {
  code: "이 과제는 코드 작성이 필수예요. 메모에 코드를 적어 주세요. 평가에서 메모의 코드도 함께 봐요.",
  diagram: "이 과제는 서버·클라이언트 도식이 필수예요. 메모에 구성 요소와 화살표로 도식을 적어 주세요.",
};

/** 메모에 꼭 적어야 하는 산출물 안내. 없으면 null */
export const artifactNote = (artifact: PtArtifact | null | undefined) => (artifact && artifact !== "none" ? ARTIFACT_NOTE[artifact] : null);

const MEMO_PLACEHOLDER: Record<PtArtifact, string> = {
  none: "핵심 주장, 근거, 적용 방안을 정리해 보세요. 발표 중에도 볼 수 있어요.",
  code: "구현할 코드와 설명할 순서를 적어 보세요. 발표 중에도 볼 수 있어요.",
  diagram: "예: 클라이언트 → (TCP) → 서버 → 카메라. 구성 요소와 통신 방식을 적어 보세요.",
};
/** 사기업 기사는 산출물이 없어(artifact 없음) 견해 발표 순서로 안내한다 */
const ARTICLE_MEMO_PLACEHOLDER = "쟁점, 내 입장, 근거, 반대 관점, 시사점을 정리해 보세요. 발표 중에도 볼 수 있어요.";

export const memoPlaceholder = (artifact: PtArtifact | null | undefined) => (artifact ? MEMO_PLACEHOLDER[artifact] : ARTICLE_MEMO_PLACEHOLDER);
