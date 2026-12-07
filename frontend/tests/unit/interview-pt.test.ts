import { describe, expect, it } from "vitest";
import {
  artifactNote,
  candidateNoun,
  clockOffset,
  isShortPresentation,
  isTask,
  memoPlaceholder,
  MIN_PRESENTATION_SECONDS,
  presentedSeconds,
  PRESENTATION_SECONDS,
  secondsLeft,
  selectedArticle,
  shouldStartPresentation,
} from "@/features/interview/pt";
import type { PtState } from "@/features/interview/types";

const at = (iso: string) => Date.parse(iso);
const state = (change: Partial<PtState> = {}): PtState => ({
  phase: "preparing",
  articles: [{ id: "1", title: "클라우드", summary: "", press: "", url: "", publishedAt: "" }],
  selectedArticleId: null,
  memo: null,
  prepEndsAt: "2026-12-04T10:20:00Z",
  presentationEndsAt: null,
  serverTime: "2026-12-04T10:00:00Z",
  ...change,
});

describe("남은 시간", () => {
  it("내 시계가 서버보다 5분 빨라도 서버 마감으로 센다", () => {
    const now = at("2026-12-04T10:05:00Z");
    const offset = clockOffset(state(), now);
    expect(secondsLeft(state().prepEndsAt, offset, now)).toBe(20 * 60);
    expect(secondsLeft(state().prepEndsAt, offset, now + 3 * 60_000)).toBe(17 * 60);
  });
  it("마감이 지나거나 없으면 0에서 멈춘다", () => {
    expect(secondsLeft("2026-12-04T10:00:00Z", 0, at("2026-12-04T10:00:30Z"))).toBe(0);
    expect(secondsLeft(null, 0, 0)).toBe(0);
  });
  it("남은 시간은 올림이라 마감 순간에만 0이다", () => {
    expect(secondsLeft("2026-12-04T10:00:01Z", 0, at("2026-12-04T10:00:00.500Z"))).toBe(1);
  });
  it("발표한 시간은 6분을 넘지 않는다", () => {
    const presenting = state({ presentationEndsAt: "2026-12-04T10:06:00Z" });
    expect(presentedSeconds(presenting, 0, at("2026-12-04T10:01:00Z"))).toBe(60);
    expect(presentedSeconds(presenting, 0, at("2026-12-04T10:30:00Z"))).toBe(PRESENTATION_SECONDS);
  });
});

describe("발표 시작", () => {
  it("준비 시간이 끝나고 기사를 골랐을 때만 시작한다", () => {
    expect(shouldStartPresentation(state({ selectedArticleId: "1" }), 0)).toBe(true);
    expect(shouldStartPresentation(state({ selectedArticleId: "1" }), 1)).toBe(false);
    expect(shouldStartPresentation(state(), 0)).toBe(false);
    expect(shouldStartPresentation(state({ phase: "presenting", selectedArticleId: "1" }), 0)).toBe(false);
  });
  it("고른 기사를 찾는다", () => {
    expect(selectedArticle(state())).toBeNull();
    expect(selectedArticle(state({ selectedArticleId: "1" }))?.title).toBe("클라우드");
  });
});

describe("짧은 발표 확인", () => {
  it("30초가 안 돼 마치려 하면 한 번 묻는다", () => {
    expect(isShortPresentation(2)).toBe(true);
    expect(isShortPresentation(MIN_PRESENTATION_SECONDS - 1)).toBe(true);
    expect(isShortPresentation(MIN_PRESENTATION_SECONDS)).toBe(false);
  });
});

describe("공기업 NCS 발표과제", () => {
  const article = { taskId: null };
  const task = { taskId: "PT-ITD-04" };

  it("과제 ID가 있으면 과제이고, 후보 중 하나라도 과제면 화면에서 과제라고 부른다", () => {
    expect(isTask(task)).toBe(true);
    expect(isTask(article)).toBe(false);
    expect(isTask({})).toBe(false);
    expect(candidateNoun([task, task, task])).toBe("과제");
    expect(candidateNoun([article, article])).toBe("기사");
  });

  it("코드·도식 과제만 메모 안내를 보이고 메모 예시 문구를 바꾼다", () => {
    expect(artifactNote("code")).toContain("코드");
    expect(artifactNote("diagram")).toContain("도식");
    expect(artifactNote("none")).toBeNull();
    expect(artifactNote(undefined)).toBeNull();
    expect(memoPlaceholder("diagram")).toContain("→");
    // 견해 발표 안내는 사기업 기사(artifact 없음)에만 보이고, 산출물 없는 공기업 과제에는 보이지 않는다
    expect(memoPlaceholder(null)).toContain("내 입장");
    expect(memoPlaceholder(undefined)).toBe(memoPlaceholder(null));
    expect(memoPlaceholder("none")).not.toContain("입장");
  });
});
