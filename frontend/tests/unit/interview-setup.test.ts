import { describe, expect, it } from "vitest";
import { chooseMode, chooseType, initialSetup, isDate, keepDateOf, longDateLabel, setupError, todayInSeoul } from "@/features/interview/setup";
import { monthDays, shiftMonth } from "@/lib/calendar";
import type { DocumentGroup, InterviewSetup, InterviewType } from "@/features/interview/types";

const group = (id: string, error: string | null = null): DocumentGroup => ({ id, name: id, shortName: id, description: "", interviewDate: null, error, createdOn: "2026-11-01", files: [] });
const groups = [group("good"), group("bad", "스캔 실패")];
const setup: InterviewSetup = { company: "private", mode: "practice", sections: [{ type: "experience", count: 5 }], groupId: "good", deleteAfter: "2026-12-10", coreValues: [], voice: "male", speed: "normal" };
const check = (change: Partial<InterviewSetup>) => setupError({ ...setup, ...change }, groups, "2026-11-25");
const one = (type: InterviewType, count = 5) => ({ sections: [{ type, count }] });

describe("setupError", () => {
  it("맞는 설정은 통과한다", () => expect(check({})).toBeUndefined());
  it.each([2, 9, 3.5])("질문 수 %s는 막는다", (count) => expect(check(one("experience", count))).toBeDefined());
  it("경험 면접은 서류 그룹이 필요하다", () => expect(check({ groupId: null })).toBeDefined());
  it("인성 면접은 서류 없이 볼 수 있지만, 고른 그룹은 확인한다", () => {
    expect(check({ ...one("personality"), groupId: null })).toBeUndefined();
    expect(check({ ...one("personality"), groupId: "bad" })).toBeDefined();
  });
  it("스캔에 실패한 그룹은 막는다", () => expect(check({ groupId: "bad" })).toBeDefined());
  it.each(["cs", "pt"] as const)("%s 면접은 서류 그룹이 필요 없다", (type) => expect(check({ ...one(type), groupId: null })).toBeUndefined());
  it("보관 날짜는 꼭 골라야 한다", () => expect(check({ deleteAfter: null })).toBe("영상 보관 기간을 골라 주세요."));
  it("오늘은 되고 어제는 막는다", () => {
    expect(check({ deleteAfter: "2026-11-25" })).toBeUndefined();
    expect(check({ deleteAfter: "2026-11-24" })).toBeDefined();
  });
  it("50일째까지 되고 51일째는 막는다", () => {
    expect(check({ deleteAfter: "2027-01-14" })).toBeUndefined();
    expect(check({ deleteAfter: "2027-01-15" })).toBeDefined();
  });
  it("기업 구분을 고르지 않으면 막는다", () => {
    expect(check({ company: null })).toBeDefined();
    expect(check({ company: "toString" as InterviewSetup["company"] })).toBeDefined();
  });
  it("정해지지 않은 유형과 방식을 막는다", () => {
    expect(check(one("group" as InterviewType))).toBeDefined();
    expect(check(one("toString" as InterviewType))).toBeDefined();
    expect(check({ sections: [] })).toBeDefined();
    expect(check({ mode: "easy" as InterviewSetup["mode"] })).toBeDefined();
    expect(check({ mode: "toString" as InterviewSetup["mode"] })).toBeDefined();
  });
});

it("없는 날짜를 거른다", () => {
  expect(isDate("2026-12-10")).toBe(true);
  expect(isDate("2026-02-30")).toBe(false);
  expect(isDate("2026-1-1")).toBe(false);
});

it("표시 문구", () => {
  expect(longDateLabel("2026-12-10")).toBe("2026년 12월 10일 (목)");
  expect(longDateLabel("2026-03-01")).toBe("2026년 3월 1일 (일)");
});

describe("달력", () => {
  it("1일 앞을 요일 수만큼 비운다", () => {
    const days = monthDays("2026-12");
    expect(days.slice(0, 3)).toEqual([null, null, "2026-12-01"]);
    expect(days).toHaveLength(2 + 31);
    expect(days.at(-1)).toBe("2026-12-31");
  });
  it("윤년 2월과 일요일에 시작하는 달", () => {
    expect(monthDays("2028-02").at(-1)).toBe("2028-02-29");
    expect(monthDays("2026-02")[0]).toBe("2026-02-01");
  });
  it("해를 넘겨 달을 옮긴다", () => {
    expect(shiftMonth("2026-12", 1)).toBe("2027-01");
    expect(shiftMonth("2026-01", -1)).toBe("2025-12");
  });
});

it("오늘은 한국 시간으로 계산한다", () => {
  expect(todayInSeoul(new Date("2026-11-24T15:30:00Z"))).toBe("2026-11-25");
});

it("면접일이 오늘부터 50일 안일 때만 보관 날짜로 쓴다", () => {
  expect(keepDateOf(null, "2026-11-25")).toBeNull();
  expect(keepDateOf("2026-11-24", "2026-11-25")).toBeNull();
  expect(keepDateOf("2026-11-25", "2026-11-25")).toBe("2026-11-25");
  expect(keepDateOf("2027-01-14", "2026-11-25")).toBe("2027-01-14");
  expect(keepDateOf("2027-01-15", "2026-11-25")).toBeNull();
});

describe("initialSetup", () => {
  const list = [group("bad", "스캔 실패"), { ...group("a"), interviewDate: "2026-12-10" }, { ...group("b"), interviewDate: "2026-11-01" }];
  it("값이 없으면 쓸 수 있는 첫 그룹과 기본값", () => {
    expect(initialSetup(list, {}, "2026-11-25")).toEqual({ company: null, mode: "practice", sections: [{ type: "experience", count: 5 }], groupId: "a", deleteAfter: "2026-12-10", coreValues: [], voice: "male", speed: "normal" });
  });
  it("인성·PT 면접도 주소로 고를 수 있다", () => {
    expect(initialSetup(list, { type: "personality" }, "2026-11-25").sections[0].type).toBe("personality");
    expect(initialSetup(list, { type: "pt" }, "2026-11-25").sections[0].type).toBe("pt");
  });
  it("주소의 값을 따르고 지난 면접일은 비운다", () => {
    expect(initialSetup(list, { group: "b", company: "public", mode: "real", type: "cs", count: "3" }, "2026-11-25")).toEqual({ company: "public", mode: "real", sections: [{ type: "cs", count: 3 }], groupId: "b", deleteAfter: null, coreValues: [], voice: "male", speed: "normal" });
  });
  it("잘못된 값과 실패한 그룹은 무시한다", () => {
    expect(initialSetup(list, { group: "bad", mode: "x", type: "toString", count: "99" }, "2026-11-25")).toMatchObject({ mode: "practice", sections: [{ type: "experience", count: 5 }], groupId: "a" });
    expect(initialSetup([], {}, "2026-11-25").groupId).toBeNull();
  });
});

describe("유형 묶기", () => {
  const real = (...types: InterviewType[]) => ({ mode: "real" as const, sections: types.map((type) => ({ type, count: 4 })) });
  it("실전 모드는 누른 순서대로 3개까지 묶고, 다시 누르면 뺀다", () => {
    expect(chooseType(real("cs"), "personality")).toEqual([{ type: "cs", count: 4 }, { type: "personality", count: 4 }]);
    expect(chooseType(real("cs", "personality", "experience"), "pt")).toEqual([{ type: "pt", count: 4 }]);
    expect(chooseType(real("cs", "personality"), "cs")).toEqual([{ type: "personality", count: 4 }]);
    expect(chooseType(real("cs"), "cs")).toEqual([{ type: "cs", count: 4 }]);
  });
  it("연습 모드와 PT는 하나만 고른다", () => {
    expect(chooseType({ mode: "practice", sections: [{ type: "cs", count: 3 }] }, "personality")).toEqual([{ type: "personality", count: 3 }]);
    expect(chooseType(real("pt"), "cs")).toEqual([{ type: "cs", count: 4 }]);
    expect(chooseMode(real("cs", "personality").sections, "practice")).toEqual([{ type: "cs", count: 4 }]);
  });
  it("묶은 설정은 실전 모드에서 서로 다른 유형만, PT 없이 받는다", () => {
    expect(check(real("experience", "cs", "personality"))).toBeUndefined();
    expect(check({ ...real("experience", "cs"), mode: "practice" })).toBeDefined();
    expect(check(real("cs", "cs"))).toBeDefined();
    expect(check(real("cs", "pt"))).toBeDefined();
    expect(check(real("experience", "cs", "personality", "pt"))).toBeDefined();
    // 경험이 있으면 서류가 필요하고, 인성만이면 서류 없이도 된다(#156)
    expect(check({ ...real("cs", "experience"), groupId: null })).toBeDefined();
    expect(check({ ...real("cs", "personality"), groupId: null })).toBeUndefined();
    expect(check({ ...real("cs"), sections: [{ type: "cs", count: 4 }, { type: "experience", count: 9 }] })).toBeDefined();
  });
});

describe("핵심가치", () => {
  const personality = (coreValues: string[]) => check({ ...one("personality"), coreValues });
  it("인성 면접은 5개까지, 각 30자까지 받는다", () => {
    expect(personality([])).toBeUndefined();
    expect(personality(["가", "나", "다", "라", "마"])).toBeUndefined();
    expect(personality(["가", "나", "다", "라", "마", "바"])).toBeDefined();
    expect(personality(["가".repeat(30)])).toBeUndefined();
    expect(personality(["가".repeat(31)])).toBeDefined();
    expect(personality([" "])).toBeDefined();
  });
  it("다른 유형에서는 받지 않는다", () => expect(check({ coreValues: ["도전"] })).toBeDefined());
  it("묶은 섹션에 인성이 있으면 받는다", () =>
    expect(check({ mode: "real", sections: [{ type: "cs", count: 3 }, { type: "personality", count: 3 }], groupId: null, coreValues: ["도전"] })).toBeUndefined());
});
