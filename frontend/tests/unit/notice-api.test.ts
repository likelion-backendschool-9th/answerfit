import { beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("server-only", () => ({}));
vi.mock("next/navigation", () => ({ notFound: () => { throw new Error("NOT_FOUND"); } }));
vi.mock("@/demo/mode", () => ({ getDataMode: vi.fn() }));
vi.mock("@/demo/notice", () => ({ listDemoNotices: vi.fn(), saveDemoNotices: vi.fn() }));
vi.mock("@/features/session/session", () => ({ getAccessToken: vi.fn(), getSession: vi.fn() }));
vi.mock("@/lib/backend-http", () => ({
  ApiError: class extends Error {},
  callBackend: vi.fn(),
}));

import { getDataMode } from "@/demo/mode";
import { listDemoNotices, saveDemoNotices } from "@/demo/notice";
import { getSession } from "@/features/session/session";
import { callBackend } from "@/lib/backend-http";
import { countNoticeView, createNotice, getNotice, listNotices, postNoticeComment, removeNotice, updateNotice, validNoticeId } from "@/features/notice/api";

describe("공지사항 데이터 모드", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    let entries = [{ notice: { id: "1", title: "공지", createdAt: "2026-11-01T00:00:00Z", views: 0 }, content: "본문", comments: [] }];
    vi.mocked(getDataMode).mockResolvedValue("mock");
    vi.mocked(listDemoNotices).mockImplementation(async () => entries);
    vi.mocked(saveDemoNotices).mockImplementation(async (items) => { entries = items as typeof entries; });
    vi.mocked(getSession).mockResolvedValue({ email: "test@example.com", nickname: "회원", role: "member" });
  });

  it("목업에서 공지 작성, 수정, 조회수, 댓글, 삭제가 연결된다", async () => {
    const created = await createNotice("새 공지", "본문");
    await updateNotice(created.id, "수정 공지", "수정 본문");
    expect((await listNotices(1)).items[0].title).toBe("수정 공지");
    expect(await countNoticeView(created.id)).toBe(1);
    expect(await countNoticeView(created.id)).toBe(2);
    await postNoticeComment(created.id, "댓글");
    expect(await getNotice(created.id)).toMatchObject({ notice: { views: 2 }, content: "수정 본문", comments: [{ author: "회원", content: "댓글" }] });
    await removeNotice(created.id);
    await expect(getNotice(created.id)).rejects.toThrow("NOT_FOUND");
    expect(callBackend).not.toHaveBeenCalled();
  });

  it("API 모드에서 요청 오류를 목업으로 대체하지 않는다", async () => {
    vi.mocked(getDataMode).mockResolvedValue("api");
    vi.mocked(callBackend).mockRejectedValue(new Error("백엔드 연결 실패"));
    await expect(listNotices(1)).rejects.toThrow("백엔드 연결 실패");
    expect(listDemoNotices).not.toHaveBeenCalled();
  });
});

describe("공지 ID 경계", () => {
  it.each([
    ["0", false], ["01", false], ["1", true],
    ["9223372036854775807", true], ["9223372036854775808", false],
    ["-1", false], ["1.0", false],
  ])("%s 유효성은 %s", (id, valid) => {
    expect(validNoticeId(id)).toBe(valid);
  });
});
