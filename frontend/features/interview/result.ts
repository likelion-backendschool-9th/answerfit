import type { CompanyType, InterviewMode, RecordType } from "./types";

export type KeywordCheck = { keyword: string; said: boolean };

/**
 * 경험 면접 메인 질문의 경험 적합도(#140). 점수에는 넣지 않는다.
 * usedTitle·level은 답변에서 등록 경험을 찾지 못했으면 null이고, comment·mismatch는 없으면 빈 문자열이다.
 */
export type ExperienceFit = {
  level: "GOOD" | "FAIR" | "POOR" | null;
  usedTitle: string | null;
  recommendedTitle: string | null;
  comment: string;
  mismatch: string;
};

/** 백엔드 형식은 모두 미확정 */
export type ResultItem = {
  id: string;
  /** Q2, Q2-1 */
  label: string;
  /** 꼬리 질문이면 원래 질문의 id */
  parentId: string | null;
  category: string;
  /** 목록에 쓰는 짧은 제목 */
  title: string;
  text: string;
  score: number | null;
  accuracy: number | null;
  accuracyNote: string;
  gaze: number | null;
  gazeNote: string;
  seconds: number | null;
  comment: string;
  /** 답변에 꼭 들어가야 할 키워드와 실제로 말했는지 */
  keywordChecks: KeywordCheck[];
  /** 심화 학습 키워드 */
  keywords: string[];
  tip: string;
  transcript: string;
  videoAvailable?: boolean;
  /** 경험 면접에서 등록 경험이 있을 때만 있다 */
  experienceFit?: ExperienceFit | null;
  /** 질문이 속한 섹션의 유형. 없으면 면접의 type이다 */
  type?: RecordType;
};

/** 묶은 면접의 한 유형. score는 그 섹션의 점수(평가 전이면 null) */
export type ResultSection = { type: RecordType; count: number; score: number | null };

export type InterviewResult = {
  id: string;
  title: string;
  /** 기업 구분이 없던 때의 면접은 null */
  company: CompanyType | null;
  mode: InterviewMode;
  type: RecordType;
  groupId: string | null;
  groupName: string | null;
  /** 시작한 시각(ISO) */
  startedAt: string;
  /** 이 날짜가 지나면 영상을 지운다(YYYY-MM-DD) */
  deleteAfter: string | null;
  /** 진행 순서대로. 묶지 않은 면접은 하나다 */
  sections?: ResultSection[];
  /** 저장된 회차 종합 점수. 기존 응답·시연 데이터에는 없을 수 있다 */
  score?: number | null;
  items: ResultItem[];
};

export type ResultState = { state: "inProgress" } | { state: "analyzing" } | { state: "failed" } | { state: "done"; result: InterviewResult };

export type Rating = { label: string; tone: "good" | "neutral" | "bad" };

/** 80 이상 우수, 60~79 준수, 60 미만 노력 필요 */
export function rateScore(score: number | null): Rating {
  if (score === null) return { label: "측정 없음", tone: "neutral" };
  if (score >= 80) return { label: "우수", tone: "good" };
  if (score >= 60) return { label: "준수", tone: "neutral" };
  return { label: "노력 필요", tone: "bad" };
}

const FIT_RATING: Record<NonNullable<ExperienceFit["level"]>, Rating> = {
  GOOD: { label: "잘 맞음", tone: "good" },
  FAIR: { label: "조금 맞음", tone: "neutral" },
  POOR: { label: "덜 맞음", tone: "bad" },
};
export const rateFit = (level: ExperienceFit["level"]): Rating | null => (level ? FIT_RATING[level] : null);

/** 보여 줄 내용이 하나도 없으면 칸을 그리지 않는다 */
export const hasExperienceFit = (fit: ExperienceFit | null | undefined): fit is ExperienceFit =>
  !!fit && !!(fit.usedTitle || fit.recommendedTitle || fit.comment);

export const FAST_UNDER = 60;
export const SLOW_OVER = 150;

/** 1분 미만 빠름, 1분~2분 30초 준수, 2분 30초 초과 느림 */
export function rateTime(seconds: number | null): Rating {
  if (seconds === null) return { label: "측정 없음", tone: "neutral" };
  if (seconds < FAST_UNDER) return { label: "빠름", tone: "bad" };
  if (seconds > SLOW_OVER) return { label: "느림", tone: "bad" };
  return { label: "준수", tone: "good" };
}

const TIME_NOTE: Record<string, string> = { 빠름: "핵심을 전하기에 조금 짧았어요", 준수: "핵심을 전하기에 알맞은 길이였어요", 느림: "핵심을 전하기에 조금 길었어요" };
export const timeNote = (seconds: number | null) => seconds === null ? "측정된 답변 시간이 없어요." : `${TIME_NOTE[rateTime(seconds).label]} · 권장 1분~2분 30초`;

const average = (values: number[]) => (values.length === 0 ? 0 : Math.round(values.reduce((sum, value) => sum + value, 0) / values.length));

const measuredAverage = (values: (number | null)[]) => {
  const measured = values.filter((value): value is number => value !== null);
  return measured.length ? average(measured) : null;
};

export function summarize(items: ResultItem[]) {
  return {
    score: measuredAverage(items.map(({ score }) => score)),
    gaze: measuredAverage(items.map(({ gaze }) => gaze)),
    seconds: measuredAverage(items.map(({ seconds }) => seconds)),
  };
}

/** 저장된 회차 점수를 우선한다. 기존 응답·시연 데이터만 화면에서 계산한다 */
export const overallScore = ({ score, sections, items }: Pick<InterviewResult, "score" | "sections" | "items">) =>
  score !== undefined ? score : sections && sections.length > 1 ? measuredAverage(sections.map(({ score }) => score)) : summarize(items).score;

export function scoreAverageLabel({ sections, items }: Pick<InterviewResult, "sections" | "items">): string {
  if (sections && sections.length > 1) {
    const count = sections.filter(({ score }) => score !== null).length;
    return count ? `섹션 ${count}개 평균` : "평가된 섹션 없음";
  }
  return `${items.length}개 문항 평균`;
}

/** 이 섹션의 질문. type이 null이면 전부다 */
export const itemsOf = ({ type, items }: Pick<InterviewResult, "type" | "items">, section: RecordType | null) =>
  section === null ? items : items.filter((item) => (item.type ?? type) === section);

export const mainItems = (items: ResultItem[]) => items.filter(({ parentId }) => parentId === null);

/** 이 질문에서 이어진 꼬리 질문 */
export const followUpOf = (items: ResultItem[], { id }: ResultItem) => items.find(({ parentId }) => parentId === id) ?? null;

/** 112 → 1:52 */
export const duration = (seconds: number | null) => seconds === null ? "–" : `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`;

/** 1452 → 24분 12초 */
export function totalDuration(seconds: number) {
  const minutes = Math.floor(seconds / 60);
  const rest = seconds % 60;
  if (minutes === 0) return `${rest}초`;
  return rest === 0 ? `${minutes}분` : `${minutes}분 ${rest}초`;
}

/** 01, 02 … 문항 번호 */
export const itemNumber = (index: number) => String(index + 1).padStart(2, "0");

const DAY_MS = 24 * 60 * 60 * 1000;

/** 날짜 사이의 일수. 지났으면 음수 */
export const daysUntil = (date: string, today: string) => Math.round((Date.parse(`${date}T00:00:00Z`) - Date.parse(`${today}T00:00:00Z`)) / DAY_MS);

export { addDays } from "@/lib/calendar";

function seoulParts(iso: string) {
  const parts = new Intl.DateTimeFormat("ko-KR", { timeZone: "Asia/Seoul", year: "numeric", month: "2-digit", day: "2-digit", weekday: "short", hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).formatToParts(new Date(iso));
  const get = (type: string) => parts.find((part) => part.type === type)?.value ?? "";
  return { date: `${get("year")}.${get("month")}.${get("day")}`, weekday: get("weekday"), time: `${get("hour")}:${get("minute")}` };
}

export function startedLabel(iso: string) {
  const { date, weekday, time } = seoulParts(iso);
  return `${date} (${weekday}) ${time}`;
}

/** 날짜와 시각이 한 덩어리로 읽히지 않게 | 로 나눈다 */
export function defaultTitle(iso: string) {
  const { date, time } = seoulParts(iso);
  return `${date} | ${time} 면접`;
}

export const TITLE_MAX = 40;

export function titleError(title: string) {
  const length = [...title].length;
  if (length < 1 || length > TITLE_MAX) return `제목은 1~${TITLE_MAX}자로 입력해 주세요.`;
}
