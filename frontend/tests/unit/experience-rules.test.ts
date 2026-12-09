import { describe, expect, it } from "vitest";
import { customKeywords, emptyExperience, emptyStory, experienceError, filterExperiences, isCustomKeyword, isNewId, formatPeriod, newId, newStoryIds, parsePasted, periodError, readDate, titleError, toExperience } from "@/features/experience/rules";
import type { Experience, Story } from "@/features/experience/types";

const story = (id: string, patch: Partial<Story> = {}): Story => ({ ...emptyStory(id), ...patch });
const item = (patch: Partial<Experience>): Experience => ({ ...emptyExperience("a", "a-1"), ...patch });

describe("기간", () => {
  it("종료일이 없으면 진행 중, 시작일이 없으면 표시하지 않는다", () => {
    expect(formatPeriod({ startedOn: "2025-03-04", endedOn: "2025-08-30" })).toBe("2025.03.04 ~ 2025.08.30");
    expect(formatPeriod({ startedOn: "2025-03-04", endedOn: null })).toBe("2025.03.04 ~ 진행 중");
    expect(formatPeriod({ startedOn: null, endedOn: null })).toBeNull();
  });

  it("종료일은 시작일과 같은 날까지 허용하고, 앞서면 막는다", () => {
    expect(periodError("2025-03-04", "2025-03-04")).toBeNull();
    expect(periodError("2025-03-04", "2025-03-03")).toBe("종료일은 시작일 이후여야 해요.");
    expect(periodError(null, "2025-03-03")).toBe("시작일을 먼저 골라 주세요.");
  });

  it("직접 적은 날짜는 일까지 읽고, 월까지만 적거나 없는 날은 막는다(백엔드가 날짜로 저장한다)", () => {
    expect(readDate("2025.3.4")).toBe("2025-03-04");
    expect(readDate("2025/03")).toBeNull();
    expect(readDate("2025.02.30")).toBeNull();
    expect(readDate("25.03.04")).toBeNull();
  });

  it("서버 입구에서도 월까지만 있거나 없는 날짜는 받지 않는다", () => {
    expect(toExperience(item({ title: "A", startedOn: "2025-03", endedOn: null }))).toBeNull();
    expect(toExperience(item({ title: "A", startedOn: "2025-02-30", endedOn: null }))).toBeNull();
  });
});

describe("새 경험 ID", () => {
  it("추가할 때마다 다르고, 주소만 보고 새 경험인지 안다", () => {
    const id = newId();
    expect(newId()).not.toBe(id);
    expect([isNewId(id), isNewId("demo-exp-1")]).toEqual([true, false]);
    expect(toExperience({ ...item({ title: "A" }), id })?.id).toBe(id);
  });
});

describe("제목", () => {
  it("공백만 있거나 100자를 넘으면 막는다", () => {
    expect(titleError("  ")).not.toBeNull();
    expect(titleError("가".repeat(100))).toBeNull();
    expect(titleError("가".repeat(101))).not.toBeNull();
  });
});

describe("서버 입구 검사", () => {
  it("형식이 틀린 값은 받지 않는다", () => {
    expect(toExperience(null)).toBeNull();
    expect(toExperience(item({ type: "WRONG" as never }))).toBeNull();
    expect(toExperience(item({ startedOn: "2025-13-40" }))).toBeNull();
    expect(toExperience(item({ stories: [] }))).toBeNull();
    expect(toExperience(item({ stories: [story("s", { keywords: [1 as never] })] }))).toBeNull();
  });

  it("역량 행 아이디가 겹치면 받지 않는다. 새로 만들 행(null)은 여럿이어도 된다", () => {
    expect(toExperience(item({ stories: [story("s"), story("s")] }))).toBeNull();
    const fresh = { ...item({ title: "A" }), id: null, stories: [{ ...story("x"), id: null }, { ...story("y"), id: null }] };
    expect(toExperience(fresh)).toMatchObject({ id: null, stories: [{ id: null }, { id: null }] });
  });

  it("글자를 다듬고 역량 행마다 겹치는 키워드를 하나로 만든다", () => {
    const result = toExperience(item({ title: " 제목 ", stories: [story("s1", { keywords: ["협업", " 협업 ", ""] }), story("s2", { keywords: ["분석력"] })] }));
    expect(result).toMatchObject({ title: "제목", stories: [{ id: "s1", keywords: ["협업"] }, { id: "s2", keywords: ["분석력"] }] });
  });
});

describe("길이", () => {
  it("소속·역할은 백엔드와 같이 100자까지 받고, 넘으면 자르지 않고 막는다", () => {
    const ok = toExperience(item({ title: "A", organization: "가".repeat(100), role: "나".repeat(80) }))!;
    expect([ok.organization.length, ok.role.length, experienceError(ok)]).toEqual([100, 80, null]);
    const long = toExperience(item({ title: "A", organization: "가".repeat(101) }))!;
    expect(long.organization).toHaveLength(101);
    expect(experienceError(long)).not.toBeNull();
  });

  it("활동 내용·성과도 5000자를 넘으면 자르지 않고 막는다", () => {
    const of = (content: string) => toExperience(item({ title: "A", stories: [story("s", { content })] }))!;
    expect(experienceError(of("가".repeat(5000)))).toBeNull();
    expect(experienceError(of("가".repeat(5001)))).not.toBeNull();
  });
});

describe("서버 ID", () => {
  it("새 역량 행은 서버가 새로 만든 ID와 보낸 순서대로 짝짓는다", () => {
    const sent = [{ ...story("x"), id: null }, { ...story("y"), id: "10" }, { ...story("z"), id: null }];
    // 서버는 남긴 행을 먼저, 새 행을 뒤에 돌려준다
    const saved = [story("10"), story("21"), story("22")];
    expect([...newStoryIds(sent, saved)]).toEqual([
      [0, "21"],
      [2, "22"],
    ]);
  });
});

describe("필터", () => {
  const contest = item({ id: "c", title: "공모전", type: "CONTEST", stories: [story("c1", { keywords: ["분석력"], content: "회귀 분석" }), story("c2", { keywords: ["협업"], content: "역할 분담" })] });
  const club = item({ id: "s", title: "스터디", type: "CLUB", stories: [story("s1", { keywords: ["협업"], content: "분석 공부" })] });

  it("키워드를 고르면 어느 역량 행에든 그 키워드가 있는 경험을 통째로 남긴다(경험 1건 = 1행)", () => {
    const shown = filterExperiences([contest, club], { type: null, keyword: "분석력", query: "" });
    expect(shown.map(({ id, stories }) => [id, stories.length])).toEqual([["c", 2]]);
  });

  it("검색어는 역량 행의 활동 내용에서도 찾고, 구분과 함께 건다", () => {
    expect(filterExperiences([contest, club], { type: null, keyword: "", query: "분석" }).map(({ id }) => id)).toEqual(["c", "s"]);
    expect(filterExperiences([contest, club], { type: "CLUB", keyword: "", query: "분석" }).map(({ id }) => id)).toEqual(["s"]);
  });

  it("서버가 비슷한 말로 찾은 경험은 글자가 없어도 남기고, 구분은 그대로 건다", () => {
    const found = (experience: { id: string }) => experience.id === "s";
    expect(filterExperiences([contest, club], { type: null, keyword: "", query: "디비" }, found).map(({ id }) => id)).toEqual(["s"]);
    expect(filterExperiences([contest, club], { type: "CONTEST", keyword: "", query: "디비" }, found)).toEqual([]);
  });

  it("내 키워드는 기본 키워드를 빼고 모든 역량 행에서 모은다", () => {
    expect(customKeywords([item({ stories: [story("1", { keywords: ["책임감", "꾸준함"] }), story("2", { keywords: ["기록"] })] })])).toEqual(["기록", "꾸준함"]);
    expect([isCustomKeyword("협업"), isCustomKeyword("꾸준함")]).toEqual([false, true]);
  });
});

describe("붙여넣기", () => {
  let n = 0;
  const id = () => `id-${++n}`;

  it("머리글을 건너뛰고 열 순서대로 읽는다", () => {
    const text = "제목\t구분\t기간\n결제 서버\t인턴\t2025.09.01 ~ 진행 중\t다라페이\t서버\t책임감, 전문성\t배치를 나눴다\t실패율 감소";
    const { items, skipped } = parsePasted(text, id);
    expect(skipped).toBe(0);
    expect(items[0]).toMatchObject({ title: "결제 서버", type: "INTERN", startedOn: "2025-09-01", endedOn: null, organization: "다라페이", role: "서버" });
    expect(items[0].stories).toMatchObject([{ keywords: ["책임감", "전문성"], content: "배치를 나눴다", result: "실패율 감소" }]);
  });

  it("병합한 셀처럼 제목이 빈 줄은 바로 위 경험의 역량 행이 된다", () => {
    const text = "공모전\t공모전·대회\t\t\t\t분석력\t회귀 분석\t혼잡 구간 도출\n\t\t\t\t\t협업\t역할 분담\t장려상";
    const { items } = parsePasted(text, id);
    expect(items).toHaveLength(1);
    expect(items[0].stories.map(({ keywords, result }) => [keywords, result])).toEqual([
      [["분석력"], "혼잡 구간 도출"],
      [["협업"], "장려상"],
    ]);
  });

  it("붙일 경험이 없는 빈 제목 줄은 건너뛴다", () => {
    expect(parsePasted("\t\t\t\t\t협업\t내용", id)).toMatchObject({ items: [], skipped: 1 });
  });

  it("거꾸로 된 기간이나 모르는 구분은 비운다", () => {
    const [row] = parsePasted("대회\t모르는 구분\t2025-08-30 ~ 2025-03-04", id).items;
    expect(row).toMatchObject({ type: null, startedOn: null, endedOn: null });
  });
});
