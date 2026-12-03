import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { FeedbackCard } from "@/app/(site)/interviews/[id]/result/_components/FeedbackCard/FeedbackCard";
import { ScoreCard } from "@/app/(site)/interviews/[id]/result/_components/ScoreCard/ScoreCard";
import { describe, expect, it } from "vitest";
import { analysisAt } from "@/features/interview/analysis";
import { addDays, daysUntil, defaultTitle, duration, followUpOf, hasExperienceFit, rateFit, itemNumber, itemsOf, overallScore, rateScore, scoreAverageLabel, rateTime, startedLabel, summarize, titleError, totalDuration, type ResultItem } from "@/features/interview/result";

const item = (id: string, score: number, gaze = 50, seconds = 100) => ({ id, score, gaze, seconds, parentId: null }) as ResultItem;

it.each([
  [100, "우수"],
  [80, "우수"],
  [79, "준수"],
  [60, "준수"],
  [59, "노력 필요"],
  [0, "노력 필요"],
])("점수 %s → %s", (score, label) => expect(rateScore(score).label).toBe(label));

it.each([
  [59, "빠름"],
  [60, "준수"],
  [150, "준수"],
  [151, "느림"],
])("답변 %s초 → %s", (seconds, label) => expect(rateTime(seconds).label).toBe(label));

describe("요약", () => {
  it("평균을 반올림한다", () => expect(summarize([item("1", 84, 60, 105), item("2", 79, 57, 112)])).toEqual({ score: 82, gaze: 59, seconds: 109 }));
  it("답변이 없으면 점수와 측정값은 없다", () => expect(summarize([])).toEqual({ score: null, gaze: null, seconds: null }));
  it("평가할 수 없었던 답변은 평균 점수에서 뺀다", () => expect(summarize([item("a", 80), { ...item("b", 0), score: null }]).score).toBe(80));
  it("원래 질문에서 이어진 꼬리 질문을 찾는다", () => {
    const follow = { ...item("a-1", 70), parentId: "a" };
    expect(followUpOf([item("a", 84), follow, item("b", 80)], item("a", 84))).toBe(follow);
    expect(followUpOf([item("a", 84), follow], item("b", 80))).toBeNull();
  });
});

it("총 시간과 문항 번호를 표시한다", () => {
  expect(totalDuration(1452)).toBe("24분 12초");
  expect(totalDuration(120)).toBe("2분");
  expect(totalDuration(45)).toBe("45초");
  expect(itemNumber(0)).toBe("01");
  expect(itemNumber(10)).toBe("11");
});

it("날짜를 센다", () => {
  expect(daysUntil("2026-12-10", "2026-11-24")).toBe(16);
  expect(daysUntil("2026-11-24", "2026-11-24")).toBe(0);
  expect(daysUntil("2026-11-23", "2026-11-24")).toBe(-1);
  expect(addDays("2026-11-25", 30)).toBe("2026-12-25");
});

it("한국 시간으로 표시한다", () => {
  expect(startedLabel("2026-11-24T14:10:00Z")).toBe("2026.11.24 (화) 23:10");
  expect(defaultTitle("2026-11-24T15:05:00Z")).toBe("2026.11.25 | 00:05 면접");
  expect(duration(112)).toBe("1:52");
  expect(duration(5)).toBe("0:05");
});

it("제목 길이를 검사한다", () => {
  expect(titleError("")).toBeDefined();
  expect(titleError("가".repeat(40))).toBeUndefined();
  expect(titleError("가".repeat(41))).toBeDefined();
});

describe("묶은 면접 결과", () => {
  const items = [{ ...item("e1", 70), type: "experience" }, { ...item("p1", 90), type: "personality" }, item("e2", 80)] as ResultItem[];
  const sections = [
    { type: "experience" as const, count: 2, score: 75 },
    { type: "personality" as const, count: 1, score: 90 },
  ];

  it("섹션 탭은 그 유형의 질문만 보여 주고, 유형이 없는 질문은 면접의 유형으로 본다", () => {
    expect(itemsOf({ type: "experience", items }, "experience").map(({ id }) => id)).toEqual(["e1", "e2"]);
    expect(itemsOf({ type: "experience", items }, "personality").map(({ id }) => id)).toEqual(["p1"]);
    expect(itemsOf({ type: "experience", items }, null)).toHaveLength(3);
  });

  it("회차 점수는 섹션 점수의 평균이고, 평가 전 섹션은 빼고 낸다", () => {
    expect(overallScore({ sections, items })).toBe(83);
    expect(overallScore({ sections: [sections[0], { ...sections[1], score: null }], items })).toBe(75);
  });

  it("반올림한 섹션 점수를 다시 평균내지 않고 저장된 회차 점수를 쓴다", () => {
    const rounded = [{ ...sections[0], score: 79 }, { ...sections[1], score: 80 }];
    expect(overallScore({ score: 79, sections: rounded, items })).toBe(79);
    expect(rateScore(overallScore({ score: 79, sections: rounded, items })).label).toBe("준수");
    expect(overallScore({ score: null, sections, items })).toBeNull();
    expect(overallScore({ score: 0, sections, items })).toBe(0);
  });

  it("평균 안내에는 점수가 있는 섹션만 센다", () => {
    expect(scoreAverageLabel({ sections, items })).toBe("섹션 2개 평균");
    expect(scoreAverageLabel({ sections: [sections[0], { ...sections[1], score: null }], items })).toBe("섹션 1개 평균");
    expect(scoreAverageLabel({ sections: sections.map((section) => ({ ...section, score: null })), items })).toBe("평가된 섹션 없음");
  });

  it("묶지 않은 면접은 질문 점수의 평균이다", () => expect(overallScore({ sections: [sections[0]], items })).toBe(80));
});

describe("analysisAt", () => {
  it.each([
    [0, 0],
    [19, 0],
    [20, 1],
    [40, 2],
    [79, 2],
    [80, 3],
    [99, 3],
  ])("%s%% → %s번째 단계", (percent, step) => expect(analysisAt(percent, 7)).toMatchObject({ step, done: false }));
  it("62%면 코멘트 7개 중 4개를 썼다", () => expect(analysisAt(62, 7)).toMatchObject({ commented: 4, total: 7 }));
  it("범위를 벗어난 값을 자른다", () => {
    expect(analysisAt(-5, 3)).toMatchObject({ percent: 0, commented: 0 });
    expect(analysisAt(140, 3)).toMatchObject({ percent: 100, commented: 3, done: true });
  });
});

it("평가 없는 점수를 0점으로 평균내지 않는다", () => {
  const failed = { ...item("failed", 0), score: null, accuracy: null };
  expect(summarize([item("done", 80), failed]).score).toBe(80);
  expect(summarize([failed]).score).toBeNull();
});

it("실패한 평가는 0점 대신 평가하지 못함으로 표시한다", () => {
  const failed: ResultItem = { id: "failed", label: "Q1", parentId: null, category: "CS 면접", title: "질문", text: "질문", score: null, accuracy: null, accuracyNote: "평가하지 못했어요.", gaze: null, gazeNote: "", seconds: null, comment: "평가하지 못했어요.", keywordChecks: [], keywords: [], tip: "", transcript: "답변" };
  const html = renderToStaticMarkup(createElement(ScoreCard, { item: failed }));
  expect(html).toContain("평가하지 못함");
  expect(html).not.toContain("100점 중 0점");
});

describe("경험 적합도", () => {
  const fit = { level: "FAIR" as const, usedTitle: "축제 예매", recommendedTitle: "검색 개선", comment: "검색 개선 경험도 잘 맞아요.", mismatch: "" };
  const card = (experienceFit: ResultItem["experienceFit"]) =>
    renderToStaticMarkup(createElement(FeedbackCard, { item: { ...item("1", 70), comment: "", keywordChecks: [], keywords: [], tip: "", experienceFit }, related: {} }));

  it("적합도 등급을 배지 문구로 바꾼다", () => {
    expect([rateFit("GOOD")?.label, rateFit("FAIR")?.label, rateFit("POOR")?.label, rateFit(null)]).toEqual(["잘 맞음", "조금 맞음", "덜 맞음", null]);
  });

  it("답한 경험·추천 경험·코멘트를 보여 주고, 다른 부분은 있을 때만 보여 준다", () => {
    const html = card(fit);
    expect(html).toContain("경험 적합도");
    expect(html).toContain("축제 예매");
    expect(html).toContain("조금 맞음");
    expect(html).toContain("검색 개선");
    expect(html).not.toContain("등록한 내용과 다르게 말한 부분");
    expect(card({ ...fit, mismatch: "기간이 달라요." })).toContain("등록한 내용과 다르게 말한 부분");
  });

  it("답변에서 경험을 찾지 못했으면 그렇게 알리고, 보여 줄 내용이 없으면 칸을 그리지 않는다", () => {
    expect(card({ ...fit, level: null, usedTitle: null })).toContain("등록한 경험 중에서 찾지 못했어요");
    const empty = { level: null, usedTitle: null, recommendedTitle: null, comment: "", mismatch: "" };
    expect(hasExperienceFit(empty)).toBe(false);
    expect(card(empty)).not.toContain("경험 적합도");
    expect(card(undefined)).not.toContain("경험 적합도");
  });
});
