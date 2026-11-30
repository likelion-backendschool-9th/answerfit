import { ACTIVITY_TYPES, type ActivityType, type Experience, type ExperienceInput, type Story } from "./types";

export const ACTIVITY_LABEL: Record<ActivityType, string> = { PROJECT: "프로젝트", INTERN: "인턴", PART_TIME: "아르바이트", CLUB: "동아리", CONTEST: "공모전·대회", ETC: "기타" };

/** 공기업은 NCS 직업기초능력 10개, 사기업은 채용 공고에 자주 나오는 역량 10개다 */
export const KEYWORD_GROUPS = {
  공기업: ["의사소통능력", "수리능력", "문제해결능력", "자기개발능력", "자원관리능력", "대인관계능력", "정보능력", "기술능력", "조직이해능력", "직업윤리"],
  사기업: ["도전정신", "책임감", "협업", "리더십", "소통", "창의성", "전문성", "고객지향", "주도성", "분석력"],
} as const;
const PRESET_KEYWORDS: readonly string[] = [...KEYWORD_GROUPS.공기업, ...KEYWORD_GROUPS.사기업];

export const TITLE_MAX = 100;
/** 소속·역할. 길이 제한은 모두 백엔드와 같다 */
export const SHORT_MAX = 100;
export const LONG_MAX = 5000;
export const KEYWORD_MAX = 20;
export const KEYWORDS_MAX = 20;
/** 한 경험을 나눠 쓸 수 있는 역량 행 수 */
export const STORIES_MAX = 20;

const keywordsOf = (items: Experience[]) => items.flatMap(({ stories }) => stories.flatMap(({ keywords }) => keywords));

/** 공기업·사기업 기본 키워드가 아니라 회원이 직접 만든 키워드인지. 화면은 점선 칩으로 구분한다 */
export const isCustomKeyword = (keyword: string) => !PRESET_KEYWORDS.includes(keyword);

/** 회원이 직접 만든 키워드. 쓰인 것만 가나다순으로 */
export function myKeywords(keywords: string[]) {
  return [...new Set(keywords)].filter(isCustomKeyword).sort((a, b) => a.localeCompare(b, "ko"));
}

export const customKeywords = (items: Experience[]) => myKeywords(keywordsOf(items));

/** 공기업·사기업·내 키워드 순서로, 쓰인 키워드만 */
export function usedKeywords(items: Experience[]) {
  const used = new Set(keywordsOf(items));
  return [...PRESET_KEYWORDS.filter((keyword) => used.has(keyword)), ...customKeywords(items)];
}

export const formatDate = (date: string) => date.replaceAll("-", ".");

/**
 * 아직 저장하지 않은 경험·역량 행의 임시 ID. 처음 저장하면 서버가 준 ID로 보낸다(saver.ts).
 * 모바일은 새 경험의 임시 ID를 주소(/experiences/new-…)로 써서 새 경험마다 주소가 다르다.
 * Next는 떠난 화면의 상태를 주소마다 보존하므로, 주소가 같으면 앞서 적은 경험이 다시 열려 덮어쓰게 된다.
 */
export const newId = () => `new-${crypto.randomUUID()}`;
export const isNewId = (id: string) => id.startsWith("new-");

/**
 * 보낸 역량 행과 서버가 돌려준 역량 행의 짝. ID를 보낸 행은 그 ID 그대로이고, 새 행(null)은 서버가 새로 만든 ID와 보낸 순서대로 짝짓는다.
 * 돌려준 값: 새 행의 위치(sent의 인덱스) → 서버 ID
 */
export function newStoryIds(sent: ExperienceInput["stories"], saved: Experience["stories"]) {
  const known = new Set(sent.flatMap(({ id }) => (id === null ? [] : [id])));
  const fresh = saved.filter(({ id }) => !known.has(id)).map(({ id }) => id);
  return new Map(sent.flatMap(({ id }, index) => (id === null && fresh.length > 0 ? [[index, fresh.shift()!] as const] : [])));
}

/** "2025.03.04 ~ 2025.08.30", 종료일이 없으면 "~ 진행 중". 시작일이 없으면 null */
export function formatPeriod({ startedOn, endedOn }: Pick<Experience, "startedOn" | "endedOn">) {
  if (!startedOn) return null;
  return `${formatDate(startedOn)} ~ ${endedOn ? formatDate(endedOn) : "진행 중"}`;
}

export function titleError(title: string) {
  if (!title.trim()) return "제목을 적어 주세요.";
  if (title.trim().length > TITLE_MAX) return `제목은 ${TITLE_MAX}자까지 적을 수 있어요.`;
  return null;
}

export function periodError(startedOn: string | null, endedOn: string | null) {
  if (endedOn && !startedOn) return "시작일을 먼저 골라 주세요.";
  if (startedOn && endedOn && endedOn < startedOn) return "종료일은 시작일 이후여야 해요.";
  return null;
}

/** YYYY-MM-DD. 백엔드가 날짜(DATE)로만 저장한다 */
const DATE = /^\d{4}-\d{2}-\d{2}$/;
/** 실제로 있는 날만 받는다. 2025-02-30 같은 값은 막는다 */
function isDate(value: unknown): value is string {
  if (typeof value !== "string" || !DATE.test(value)) return false;
  const date = new Date(`${value}T00:00:00Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().startsWith(value);
}
/** 길이를 넘어도 자르지 않는다. 저장은 경험 전체를 보내므로, 자르면 고치지 않은 값까지 덮어쓴다(길이는 experienceError가 막는다) */
const text = (value: unknown) => (typeof value === "string" ? value.trim() : "");
/** null이면 새로 만든다 */
const isId = (value: unknown): value is string | null => value === null || (typeof value === "string" && value.length > 0 && value.length <= 64);
const cleanKeywords = (keywords: string[]) => [...new Set(keywords.map((keyword) => keyword.trim().slice(0, KEYWORD_MAX)).filter(Boolean))].slice(0, KEYWORDS_MAX);

function toStory(value: unknown): ExperienceInput["stories"][number] | null {
  if (typeof value !== "object" || value === null) return null;
  const input = value as Record<string, unknown>;
  if (!isId(input.id) || !Array.isArray(input.keywords) || input.keywords.length > KEYWORDS_MAX || !input.keywords.every((keyword) => typeof keyword === "string")) return null;
  return { id: input.id, keywords: cleanKeywords(input.keywords as string[]), content: text(input.content), result: text(input.result) };
}

/** 화면에서 받은 값을 저장 요청으로 고친다. 형식이 틀리면 null(서버 액션의 입구) */
export function toExperience(value: unknown): ExperienceInput | null {
  if (typeof value !== "object" || value === null) return null;
  const input = value as Record<string, unknown>;
  if (!isId(input.id) || typeof input.title !== "string") return null;
  if (input.type !== null && !ACTIVITY_TYPES.includes(input.type as ActivityType)) return null;
  if ((input.startedOn !== null && !isDate(input.startedOn)) || (input.endedOn !== null && !isDate(input.endedOn))) return null;
  if (!Array.isArray(input.stories) || input.stories.length === 0 || input.stories.length > STORIES_MAX) return null;
  const stories = input.stories.map(toStory);
  const ids = stories.flatMap((story) => (story?.id ? [story.id] : []));
  if (stories.some((story) => !story) || new Set(ids).size !== ids.length) return null;
  return {
    id: input.id,
    title: input.title.trim(),
    type: input.type as ActivityType | null,
    startedOn: input.startedOn as string | null,
    endedOn: input.endedOn as string | null,
    organization: text(input.organization),
    role: text(input.role),
    stories: stories as ExperienceInput["stories"],
  };
}

function lengthError({ organization, role, stories }: ExperienceInput) {
  if (organization.length > SHORT_MAX || role.length > SHORT_MAX) return `소속과 역할은 ${SHORT_MAX}자까지 적을 수 있어요.`;
  if (stories.some(({ content, result }) => content.length > LONG_MAX || result.length > LONG_MAX)) return `활동 내용과 성과는 ${LONG_MAX}자까지 적을 수 있어요.`;
  return null;
}

export const experienceError = (experience: ExperienceInput) => titleError(experience.title) ?? periodError(experience.startedOn, experience.endedOn) ?? lengthError(experience);

export const emptyStory = (id: string): Story => ({ id, keywords: [], content: "", result: "" });

export const emptyExperience = (id: string, storyId: string): Experience => ({ id, title: "", type: null, startedOn: null, endedOn: null, organization: "", role: "", stories: [emptyStory(storyId)] });

export type ExperienceFilter = { type: ActivityType | null; keyword: string; query: string };

/** 구분·키워드(어느 역량 행에든 달려 있으면)·검색어(제목·소속·역할·활동 내용·성과)로 경험을 거른다 */
export function filterExperiences(items: Experience[], { type, keyword, query }: ExperienceFilter): Experience[] {
  const word = query.trim().toLowerCase();
  const has = (value: string) => value.toLowerCase().includes(word);
  return items.filter(
    (item) =>
      (!type || item.type === type) &&
      (!keyword || item.stories.some(({ keywords }) => keywords.includes(keyword))) &&
      (!word || [item.title, item.organization, item.role].some(has) || item.stories.some(({ content, result }) => has(content) || has(result))),
  );
}

const LABEL_TO_TYPE = new Map(Object.entries(ACTIVITY_LABEL).map(([type, label]) => [label, type as ActivityType]));

/** 2025.03.04, 2025-03-04, 2025/3/4를 YYYY-MM-DD로. 날짜가 아니면 null */
export function readDate(value: string) {
  const match = value.trim().match(/^(\d{4})[.\-/]\s*(\d{1,2})[.\-/]\s*(\d{1,2})\.?$/);
  if (!match) return null;
  const date = [match[1], match[2], match[3]].map((part) => part.padStart(2, "0")).join("-");
  return isDate(date) ? date : null;
}

function readPeriod(value: string) {
  const [start = "", end = ""] = value.split("~");
  const startedOn = readDate(start);
  const endedOn = readDate(end);
  return startedOn && !periodError(startedOn, endedOn) ? { startedOn, endedOn } : { startedOn: null, endedOn: null };
}

/**
 * 엑셀·구글 시트에서 복사한 표(탭으로 나눈 줄)를 경험으로 읽는다.
 * 열 순서는 표와 같다: 제목, 구분, 기간, 소속, 역할, 역량 키워드(쉼표), 활동 내용, 성과. 첫 줄이 "제목"으로 시작하면 머리글로 보고 건너뛴다.
 * 엑셀에서 병합한 셀을 복사하면 아래 줄의 제목이 비므로, 제목이 빈 줄은 바로 위 경험의 역량 행으로 붙인다. 붙일 경험이 없으면 건너뛰고 그 수를 돌려준다.
 * shortcut: 따옴표로 감싼 셀 안의 줄바꿈은 줄로 나뉜다. 여러 줄 성과를 붙여 넣는 요청이 오면 따옴표를 읽는다.
 */
export function parsePasted(pasted: string, newId: () => string) {
  const lines = pasted.split(/\r?\n/).filter((line) => line.trim());
  if (lines[0]?.split("\t")[0].trim() === "제목") lines.shift();
  const items: Experience[] = [];
  let skipped = 0;
  for (const line of lines) {
    const [title = "", type = "", period = "", organization = "", role = "", keywords = "", content = "", result = ""] = line.split("\t").map((cell) => cell.trim());
    const story = { id: newId(), keywords: cleanKeywords(keywords.split(",")), content: content.slice(0, LONG_MAX), result: result.slice(0, LONG_MAX) };
    const previous = items.at(-1);
    if (!title.trim() && previous && previous.stories.length < STORIES_MAX) {
      previous.stories.push(story);
      continue;
    }
    if (titleError(title)) {
      skipped += 1;
      continue;
    }
    items.push({
      id: newId(),
      title,
      type: LABEL_TO_TYPE.get(type) ?? null,
      ...readPeriod(period),
      organization: organization.slice(0, SHORT_MAX),
      role: role.slice(0, SHORT_MAX),
      stories: [story],
    });
  }
  return { items, skipped };
}
