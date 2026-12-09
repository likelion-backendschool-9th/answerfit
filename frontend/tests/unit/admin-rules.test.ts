import { describe, expect, it } from "vitest";
import { pageNumbers } from "@/components/ui/Pagination/pages";
import { auditLogsHref, readAuditLogQuery, bankHref, errorLogsHref, errorLogTime, readErrorLogQuery, searchErrorLogs, changedFields, cleanDraft, countReasons, dayLabel, draftErrors, isSuspended, MESSAGE_MAX, messageError, membersHref, MOCK_CATEGORIES, moderationReasonError, partialListNotice, pickReport, readBankQuery, readInterviewLimit, readMemberQuery, readTab, reasonLabel, releaseOn, reportHref, searchBank, searchMembers, seenLabel, shortTime, sortReasons, suspendedLabel, suspendError, tabHref } from "@/features/admin/rules";
import type { AdminMember, ErrorLog, BankQuestion, QuestionDraft, ReportedQuestion, ReportStatus } from "@/features/admin/types";

const q = (id: string, change: Partial<BankQuestion> = {}): BankQuestion => ({ id, code: `Q-${id}`, revision: "0", kind: "cs", categoryId: "네트워크", category: "네트워크", text: `질문 ${id}`, answerState: "ready", hidden: false, source: null, likes: 0, updatedOn: "2026-11-01", answer: "", hint: "", keywords: [], canRestore: false, canRegenerate: true, ...change });
const m = (id: string, change: Partial<AdminMember> = {}): AdminMember => ({ id, nickname: id, email: `${id}@example.com`, provider: "local", joinedOn: "2026-11-01", lastSeenOn: "2026-11-01", interviews: 0, questions: 0, suspension: null, interviewLimit: 3, customInterviewLimit: false, ...change });

describe("문제 은행", () => {
  const list = [q("0412"), q("0388", { kind: "personality", categoryId: "협업", category: "협업", text: "의견이 갈렸을 때" }), q("0391", { categoryId: "운영체제", category: "운영체제" })];
  const ids = (params: Record<string, string>) => searchBank(list, readBankQuery(params)).items.map(({ id }) => id);
  it("분류와 카테고리로 거른다", () => {
    expect(ids({ kind: "personality" })).toEqual(["0388"]);
    expect(ids({ category: "운영체제" })).toEqual(["0391"]);
  });
  it("내용과 ID로 찾는다", () => {
    expect(ids({ q: "의견" })).toEqual(["0388"]);
    expect(ids({ q: "q-0412" })).toEqual(["0412"]);
  });
  it("보여 주는 범위", () => {
    const many = Array.from({ length: 12 }, (_, i) => q(String(i)));
    expect(searchBank(many, readBankQuery({ page: "2" }))).toMatchObject({ from: 11, to: 12, total: 12, pages: 2 });
    expect(searchBank([], readBankQuery({}))).toMatchObject({ from: 0, to: 0, pages: 1 });
  });
  it("주소를 다시 읽으면 같다", () => {
    const query = readBankQuery({ kind: "cs", category: "웹", q: "a&b", page: "3" });
    expect(readBankQuery(Object.fromEntries(new URL(bankHref(query, { page: 3 }), "http://x").searchParams))).toEqual(query);
    expect(readTab({ tab: "reports" })).toBe("reports");
    expect(readTab({ tab: "x" })).toBe("bank");
  });
  it("검색어는 코드 포인트로 100자까지 자른다", () => {
    expect([...readBankQuery({ q: "😀".repeat(101) }).keyword]).toHaveLength(100);
  });
});

describe("질문 편집", () => {
  const draft: QuestionDraft = { kind: "cs", categoryId: "웹", text: "CORS가 무엇인가요?", answer: "답", hint: "", keywords: ["a"] };
  it("맞으면 오류가 없다", () => expect(draftErrors(draft, MOCK_CATEGORIES)).toEqual({}));
  it("CS는 분류가 꼭 있고, 인성은 비워도 된다", () => {
    expect(draftErrors({ ...draft, categoryId: "협업" }, MOCK_CATEGORIES)).toHaveProperty("category");
    expect(draftErrors({ ...draft, categoryId: "" }, MOCK_CATEGORIES)).toHaveProperty("category");
    expect(draftErrors({ ...draft, kind: "personality", categoryId: "협업" }, MOCK_CATEGORIES)).toEqual({});
    expect(draftErrors({ ...draft, kind: "personality", categoryId: "" }, MOCK_CATEGORIES)).toEqual({});
  });
  it("길이를 검사한다. 질문은 사용자와 같은 10자부터다", () => {
    expect(draftErrors({ ...draft, text: "아홉글자질문입니다" }, MOCK_CATEGORIES)).toHaveProperty("text");
    expect(draftErrors({ ...draft, answer: "" }, MOCK_CATEGORIES)).toHaveProperty("answer");
    expect(draftErrors({ ...draft, answer: "가".repeat(2001) }, MOCK_CATEGORIES)).toHaveProperty("answer");
    expect(draftErrors({ ...draft, hint: "가".repeat(2001) }, MOCK_CATEGORIES)).toHaveProperty("hint");
    expect(draftErrors({ ...draft, keywords: Array(11).fill("a") }, MOCK_CATEGORIES)).toHaveProperty("keywords");
  });
  it("빈 키워드와 중복을 빼고, 빈 힌트는 비운다", () =>
    expect(cleanDraft({ ...draft, text: " 질문 ", hint: "  ", keywords: ["a", " a ", "", "b"] })).toMatchObject({ text: "질문", hint: "", keywords: ["a", "b"] }));
  it("바뀐 칸만 보낸다", () => {
    const before = q("1", { categoryId: "웹", text: "CORS가 무엇인가요?", answer: "답", hint: "힌트", keywords: ["a"] });
    expect(changedFields(before, { ...draft, hint: "힌트" })).toEqual({});
    expect(changedFields(before, { ...draft, hint: "" })).toEqual({ hint: null });
    expect(changedFields(before, { ...draft, hint: "힌트", answer: "새 답", keywords: ["a", "b"] })).toEqual({ modelAnswer: "새 답", keywords: ["a", "b"] });
    expect(changedFields(q("2", { kind: "personality", categoryId: null }), { ...draft, kind: "personality", categoryId: "", text: "질문 2", answer: "", hint: "", keywords: [] })).toEqual({});
  });
});

describe("신고", () => {
  it("사유를 많은 것부터 센다", () => {
    const entry = (reason: string) => ({ reason });
    expect(countReasons([entry("기타"), entry("모범답안이 틀렸어요"), entry("모범답안이 틀렸어요")])).toEqual([
      { reason: "모범답안이 틀렸어요", count: 2 },
      { reason: "기타", count: 1 },
    ]);
  });
  it("백엔드 사유 코드를 문장으로 바꾸고 0건은 뺀다", () => {
    expect(reasonLabel("WRONG_ANSWER")).toBe("모범답안이 틀렸어요");
    expect(sortReasons({ WRONG_QUESTION: 1, WRONG_ANSWER: 3, DUPLICATE: 0, INAPPROPRIATE: 0, ETC: 0 })).toEqual([
      { reason: "모범답안이 틀렸어요", count: 3 },
      { reason: "질문 내용이 사실과 달라요", count: 1 },
    ]);
  });
  it("조치·반려 사유는 1~300자다", () => {
    expect(moderationReasonError(" ")).toBeDefined();
    expect(moderationReasonError("가".repeat(301))).toBeDefined();
    expect(moderationReasonError("광고")).toBeUndefined();
  });
});

describe("회원", () => {
  const list = [m("a", { joinedOn: "2026-09-01", interviews: 9 }), m("b", { provider: "github", lastSeenOn: "2026-11-25" }), m("c", { suspension: { releaseOn: null, reason: "" } })];
  const ids = (params: Record<string, string>) => searchMembers(list, readMemberQuery(params)).items.map(({ id }) => id);
  it("상태, 가입 방식, 이름으로 거른다", () => {
    expect(ids({ status: "suspended" })).toEqual(["c"]);
    expect(ids({ status: "active" })).toEqual(["b", "a"]);
    expect(ids({ provider: "github" })).toEqual(["b"]);
    expect(ids({ q: "A@EXAMPLE" })).toEqual(["a"]);
  });
  it("정렬한다", () => {
    expect(ids({ sort: "interviews" })[0]).toBe("a");
    expect(ids({ sort: "seen" })[0]).toBe("b");
  });
  it("주소를 다시 읽으면 같다", () => {
    const query = readMemberQuery({ status: "active", provider: "kakao", q: "지우", sort: "seen", page: "2" });
    expect(readMemberQuery(Object.fromEntries(new URL(membersHref(query, { page: 2 }), "http://x").searchParams))).toEqual(query);
    expect(readMemberQuery({ provider: "toString" }).provider).toBeNull();
  });
});

describe("이용 정지", () => {
  it("풀리는 날을 계산한다", () => {
    expect(releaseOn("week", "2026-11-25")).toBe("2026-12-02");
    expect(releaseOn("month", "2026-11-25")).toBe("2026-12-25");
    expect(releaseOn("forever", "2026-11-25")).toBeNull();
  });
  it("풀리는 날 0시부터 정지가 아니다", () => {
    expect(isSuspended("2026-12-02", "2026-12-01")).toBe(true);
    expect(isSuspended("2026-12-02", "2026-12-02")).toBe(false);
    expect(isSuspended(null, "2030-01-01")).toBe(true);
  });
  it("표시 문구", () => {
    expect(suspendedLabel("2026-12-02")).toBe("정지 · 12.01까지");
    expect(suspendedLabel(null)).toBe("정지 · 영구");
    expect(dayLabel("2026-12-02")).toBe("2026.12.02 (수)");
    expect(seenLabel("2026-11-25", "2026-11-25")).toBe("오늘");
    expect(seenLabel("2026-11-24", "2026-11-25")).toBe("어제");
    expect(seenLabel("2026-11-20", "2026-11-25")).toBe("11.20");
  });
  it("기간과 사유가 필요하다", () => {
    expect(suspendError("week", "사유")).toBeUndefined();
    expect(suspendError("day", "사유")).toBeDefined();
    expect(suspendError("week", "")).toBeDefined();
    expect(suspendError("week", "가".repeat(301))).toBeDefined();
  });
});

describe("쪽 번호", () => {
  it.each([
    [1, 3, [1, 2, 3]],
    [1, 42, [1, 2, 3, null, 42]],
    [20, 42, [1, null, 19, 20, 21, null, 42]],
    [42, 42, [1, null, 40, 41, 42]],
    [3, 42, [1, 2, 3, 4, null, 42]],
  ])("%s / %s", (page, pages, expected) => expect(pageNumbers(page, pages)).toEqual(expected));
});

describe("신고 패널", () => {
  const r = (id: string, status: ReportStatus): ReportedQuestion => ({ id, code: id, text: id, status, pendingCount: 0, reportCount: 1, latestAt: "", reasons: [], entries: [] });
  const list = [r("a", "closed"), r("b", "waiting"), r("c", "hidden")];
  it("고른 신고를 보여 준다", () => expect(pickReport(list, "c")?.id).toBe("c"));
  it("고르지 않았거나 없는 신고면 처리할 것부터 보여 준다", () => {
    expect(pickReport(list, undefined)?.id).toBe("b");
    expect(pickReport(list, "gone")?.id).toBe("b");
    expect(pickReport([r("a", "closed")], undefined)?.id).toBe("a");
    expect(pickReport([], undefined)).toBeNull();
  });
  it("닫으면 보여 주지 않는다", () => expect(pickReport(list, new URL(reportHref(null), "http://x").searchParams.get("report")!)).toBeNull());
});

it("탭 주소를 다시 읽으면 같다", () => {
  for (const tab of ["bank", "pending", "reports"] as const) expect(readTab(Object.fromEntries(new URL(tabHref(tab), "http://x").searchParams))).toBe(tab);
});

it("짧은 시각은 서울 기준이다", () => expect(shortTime("2026-11-24T14:52:00Z")).toBe("11.24 23:52"));

describe("승인 대기·신고 목록", () => {
  it("전체가 받은 것보다 많을 때만 일부라고 알린다", () => {
    expect(partialListNotice(100, 100)).toBeNull();
    expect(partialListNotice(3, 3)).toBeNull();
    expect(partialListNotice(100, 101)).toBe("전체 101건 중 최근 100건만 보여요.");
  });
});

describe("계정당 면접 한도", () => {
  it("비우면 기본값, 0~100회만 받는다", () => {
    expect(readInterviewLimit(" ")).toEqual({ value: null });
    expect(readInterviewLimit("0")).toEqual({ value: 0 });
    expect(readInterviewLimit("100")).toEqual({ value: 100 });
    expect(readInterviewLimit("101")).toHaveProperty("error");
    expect(readInterviewLimit("-1")).toHaveProperty("error");
    expect(readInterviewLimit("2.5")).toHaveProperty("error");
  });
});

describe("오류 로그", () => {
  const log = (id: string, change: Partial<ErrorLog> = {}): ErrorLog => ({ id, at: "2026-12-02T15:30:00Z", source: "BACKEND", level: "ERROR", logger: "a.B", message: `m${id}`, exception: null, ...change });
  const list = [log("1"), log("2", { level: "WARN" }), log("3", { source: "AI", at: "2026-12-02T14:59:59Z" })];
  const ids = (params: Record<string, string>) => searchErrorLogs(list, readErrorLogQuery(params)).items.map(({ id }) => id);
  it("기본은 오류만, 고르면 경고나 전체를 본다", () => {
    expect(ids({})).toEqual(["1", "3"]);
    expect(ids({ level: "warn" })).toEqual(["2"]);
    expect(ids({ level: "all", source: "ai" })).toEqual(["3"]);
  });
  it("날짜는 서울 기준으로 끝 날을 포함한다", () => {
    expect(errorLogTime("2026-12-02T15:30:00Z")).toBe("2026-12-03 00:30:00");
    expect(ids({ since: "2026-12-03" })).toEqual(["1"]);
    expect(ids({ until: "2026-12-02" })).toEqual(["3"]);
    expect(readErrorLogQuery({ since: "12/03" }).since).toBe("");
  });
  it("주소를 다시 읽으면 같다", () => {
    for (const query of [readErrorLogQuery({}), readErrorLogQuery({ level: "all", source: "backend", since: "2026-12-01", until: "2026-12-03", page: "2" })]) {
      expect(readErrorLogQuery(Object.fromEntries(new URL(errorLogsHref(query, { page: query.page }), "http://x").searchParams))).toEqual(query);
    }
    expect(errorLogsHref(readErrorLogQuery({}))).toBe("/admin/error-logs");
  });
});

describe("관리자 이력 조건", () => {
  it("모르는 조치와 날짜는 버리고 주소로 되돌린다", () => {
    expect(readAuditLogQuery({ action: "constructor", since: "어제", actor: "" })).toEqual({ actorId: null, action: null, since: "", until: "", page: 1 });
    const query = readAuditLogQuery({ actor: "7", action: "MEMBER_SUSPEND", since: "2026-12-01", page: "3" });
    expect(auditLogsHref(query)).toBe("/admin/audit-logs?actor=7&action=MEMBER_SUSPEND&since=2026-12-01");
    expect(auditLogsHref(query, { page: 2 })).toContain("page=2");
  });
});

describe("관리자 메시지", () => {
  it("줄바꿈 없는 1~200자만 받는다", () => {
    expect(messageError("  점검 안내  ")).toBeUndefined();
    expect(messageError("가".repeat(MESSAGE_MAX))).toBeUndefined();
    expect(messageError("   ")).toBeDefined();
    expect(messageError("가".repeat(MESSAGE_MAX + 1))).toBeDefined();
    expect(messageError("첫 줄\n둘째 줄")).toBeDefined();
  });
});
