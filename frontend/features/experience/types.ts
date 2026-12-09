/** 백엔드 ActivityType 값. 화면 순서대로 둔다 */
export const ACTIVITY_TYPES = ["PROJECT", "INTERN", "PART_TIME", "CLUB", "CONTEST", "ETC"] as const;
export type ActivityType = (typeof ACTIVITY_TYPES)[number];

/**
 * 한 경험을 역량 하나의 관점으로 적은 서술. 같은 공모전을 "분석력"과 "협업"으로 나눠 쓰면 서술이 두 개다.
 * 면접에서 역량별로 다른 일화를 꺼내 쓰기 위해서다. 표에서는 경험 한 행의 셀 안에 줄로 보인다.
 */
export type Story = {
  id: string;
  keywords: string[];
  /** 활동 내용(상황·과제·행동) */
  content: string;
  result: string;
};

/**
 * 날짜는 YYYY-MM-DD, 종료일이 없으면 진행 중이다. 서술은 하나 이상이다.
 * ID는 서버가 만든다. 아직 저장하지 않은 경험·역량 행은 화면이 만든 임시 ID("new-…")를 쓴다(rules.ts의 newId)
 */
export type Experience = {
  id: string;
  title: string;
  type: ActivityType | null;
  startedOn: string | null;
  endedOn: string | null;
  organization: string;
  role: string;
  stories: Story[];
};

/** 저장 요청. id가 null이면 새로 만든다(경험은 POST, 역량 행은 새 행) */
export type ExperienceInput = Omit<Experience, "id" | "stories"> & { id: string | null; stories: (Omit<Story, "id"> & { id: string | null })[] };

/** 표의 열. 키워드·활동 내용·성과는 역량 행(stories)에서 모아 보여 준다 */
export type Column = "title" | "type" | "period" | "organization" | "role" | "keywords" | "content" | "result";

/** 셀 하나를 고칠 때 바뀌는 값 */
export type Patch = Partial<Omit<Experience, "id">>;

/** 서버 검색 결과. ids는 서버 ID, interpretedKeyword는 검색어를 넓혀 찾은 사전 대표어 */
export type ExperienceHits = { ids: string[]; interpretedKeyword: string | null };
