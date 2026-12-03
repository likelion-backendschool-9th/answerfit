import { addDays } from "@/lib/calendar";
import type { CompanyType, DocumentGroup, InterviewMode, InterviewSection, InterviewSetup, InterviewType, SpeechSpeed, SpeechVoice } from "./types";

export const COUNTS = [3, 4, 5, 6, 7, 8];
/** 백엔드와 같다. 가치 질문이 질문 수를 다 차지하지 않을 만큼 받는다 */
export const CORE_VALUE_COUNT = 5;
export const CORE_VALUE_MAX = 30;
export const COMPANY_LABEL: Record<CompanyType, string> = { public: "공기업", private: "사기업" };
export const MODE_LABEL: Record<InterviewMode, string> = { practice: "연습 모드", real: "실전 모드" };
export const TYPE_LABEL: Record<InterviewType, string> = { experience: "경험 면접", cs: "CS 면접", personality: "인성 · 컬쳐핏 면접", pt: "PT 면접" };
export const VOICE_LABEL: Record<SpeechVoice, string> = { male: "남성", female: "여성" };
export const SPEED_LABEL: Record<SpeechSpeed, string> = { slow: "느리게", normal: "보통", fast: "빠르게" };
export const KEEP_DAYS = 30;
/** 영상을 보관할 수 있는 가장 긴 기간(일) */
export const KEEP_MAX_DAYS = 50;

export const lastKeepDate = (today: string) => addDays(today, KEEP_MAX_DAYS);

/** 보관 날짜로 쓸 수 있는 면접일만 남긴다. 지났거나 너무 먼 날은 비운다 */
export const keepDateOf = (interviewDate: string | null, today: string) =>
  interviewDate && interviewDate >= today && interviewDate <= lastKeepDate(today) ? interviewDate : null;

/** 자소서·직무기술서로 질문을 만드는 유형 */
export const needsDocuments = (type: InterviewType) => type === "experience" || type === "personality";
export const sectionsNeedDocuments = (sections: InterviewSection[]) => sections.some(({ type }) => needsDocuments(type));
/** 핵심가치는 인성 면접에서만 쓴다 */
export const hasPersonality = (sections: InterviewSection[]) => sections.some(({ type }) => type === "personality");

/** 실전 모드에서 묶을 수 있는 유형 수 */
export const MAX_SECTIONS = 3;

/**
 * 유형 카드를 눌렀을 때의 섹션. 연습 모드와 PT는 하나만 고른다.
 * 실전 모드는 누른 순서대로 3개까지 묶고, 고른 유형을 다시 누르면 뺀다(하나는 남긴다).
 */
export function chooseType({ mode, sections }: Pick<InterviewSetup, "mode" | "sections">, type: InterviewType): InterviewSection[] {
  const count = sections.find((section) => section.type === type)?.count ?? sections[0]?.count ?? 5;
  if (mode === "practice" || type === "pt" || sections.some((section) => section.type === "pt")) return [{ type, count }];
  if (sections.some((section) => section.type === type)) return sections.length > 1 ? sections.filter((section) => section.type !== type) : sections;
  return sections.length < MAX_SECTIONS ? [...sections, { type, count }] : sections;
}

/** 연습 모드로 바꾸면 첫 유형만 남긴다 */
export const chooseMode = (sections: InterviewSection[], mode: InterviewMode): InterviewSection[] => (mode === "practice" ? sections.slice(0, 1) : sections);

const WEEKDAYS = ["일", "월", "화", "수", "목", "금", "토"];

/** 2026-12-10 → 2026년 12월 10일 (목) */
export function longDateLabel(date: string) {
  const [year, month, day] = date.split("-").map(Number);
  return `${year}년 ${month}월 ${day}일 (${WEEKDAYS[new Date(Date.UTC(year, month - 1, day)).getUTCDay()]})`;
}

/** 실제로 있는 날짜인지 본다. 2026-02-30 같은 값은 막는다 */
export function isDate(value: string) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(`${value}T00:00:00Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().startsWith(value);
}

/** 화면과 서버가 함께 쓰는 검사. 문제가 없으면 undefined */
export function setupError(setup: InterviewSetup, groups: DocumentGroup[], today: string): string | undefined {
  if (!setup.company || !Object.hasOwn(COMPANY_LABEL, setup.company)) return "공기업과 사기업 중에서 골라 주세요.";
  if (!Object.hasOwn(MODE_LABEL, setup.mode)) return "진행 방식을 골라 주세요.";
  const { sections } = setup;
  if (sections.length === 0 || sections.some(({ type }) => !Object.hasOwn(TYPE_LABEL, type))) return "면접 유형을 골라 주세요.";
  if (sections.length > 1) {
    if (setup.mode !== "real") return "유형 묶기는 실전 모드에서만 할 수 있어요.";
    if (sections.length > MAX_SECTIONS) return `면접 유형은 ${MAX_SECTIONS}개까지 묶을 수 있어요.`;
    if (new Set(sections.map(({ type }) => type)).size !== sections.length) return "같은 유형은 한 번만 고를 수 있어요.";
    if (sections.some(({ type }) => type === "pt")) return "PT 면접은 다른 유형과 묶을 수 없어요.";
  }
  if (sections.some(({ count }) => !COUNTS.includes(count))) return "질문 수를 3~8개 중에서 골라 주세요.";
  if (setup.coreValues.length > 0 && !hasPersonality(sections)) return "핵심가치는 인성 면접에서만 입력할 수 있어요.";
  if (setup.coreValues.length > CORE_VALUE_COUNT || setup.coreValues.some((value) => !value.trim() || value.length > CORE_VALUE_MAX))
    return `핵심가치는 ${CORE_VALUE_COUNT}개까지, 각 ${CORE_VALUE_MAX}자 이내로 입력해 주세요.`;
  if (!Object.hasOwn(VOICE_LABEL, setup.voice) || !Object.hasOwn(SPEED_LABEL, setup.speed)) return "면접관 목소리와 속도를 골라 주세요.";
  if (setup.deleteAfter === null) return "영상 보관 기간을 골라 주세요.";
  if (!isDate(setup.deleteAfter)) return "영상 보관 날짜가 올바르지 않아요.";
  if (setup.deleteAfter < today) return "영상 보관 날짜는 오늘부터 고를 수 있어요.";
  if (setup.deleteAfter > lastKeepDate(today)) return `영상은 최대 ${KEEP_MAX_DAYS}일까지 보관할 수 있어요.`;
  if (!sectionsNeedDocuments(sections)) return undefined;
  // 인성 면접은 서류 없이도 본다. 그때는 직접 입력한 핵심가치로만 컬처핏을 평가한다. 경험 면접이 있으면 서류가 꼭 필요하다
  if (sections.every(({ type }) => type !== "experience") && setup.groupId === null) return undefined;
  const group = groups.find(({ id }) => id === setup.groupId);
  if (!group) return "서류 그룹을 골라 주세요.";
  if (group.error) return "스캔에 실패한 서류 그룹은 쓸 수 없어요.";
}

export const GROUP_NAME_MAX = 30;

export function groupNameError(name: string) {
  const length = [...name].length;
  if (length < 1 || length > GROUP_NAME_MAX) return `이름은 1~${GROUP_NAME_MAX}자로 입력해 주세요.`;
}

type Params = Record<string, string | string[] | undefined>;

/** 주소의 값으로 처음 설정을 정한다. 잘못된 값은 기본값으로 둔다 */
export function initialSetup(groups: DocumentGroup[], params: Params, today: string): InterviewSetup {
  const usable = groups.filter(({ error }) => !error);
  const group = usable.find(({ id }) => id === params.group) ?? usable[0] ?? null;
  const count = Number(params.count);
  return {
    company: params.company === "public" || params.company === "private" ? params.company : null,
    mode: params.mode === "real" ? "real" : "practice",
    sections: [
      {
        type: typeof params.type === "string" && Object.hasOwn(TYPE_LABEL, params.type) ? (params.type as InterviewType) : "experience",
        count: COUNTS.includes(count) ? count : 5,
      },
    ],
    groupId: group?.id ?? null,
    deleteAfter: keepDateOf(group?.interviewDate ?? null, today),
    coreValues: [],
    voice: "male",
    speed: "normal",
  };
}

/** 한국 시간 기준 오늘(YYYY-MM-DD) */
export const todayInSeoul = (now: Date) => new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Seoul" }).format(now);
