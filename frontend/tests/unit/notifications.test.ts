import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { GET as stream } from "@/app/api/notifications/stream/route";
import { getNotificationInbox, markNotificationRead } from "@/features/notification/api";
import { newestFirst, notificationHref, notificationTime } from "@/features/notification/rules";
import type { Notification } from "@/features/notification/types";

const mocks = vi.hoisted(() => ({
  member: vi.fn(), mode: vi.fn(), token: vi.fn(), records: new Map<string, unknown>(),
}));
vi.mock("server-only", () => ({}));
vi.mock("@/features/session/guard", () => ({ requireMember: mocks.member }));
vi.mock("@/features/session/session", () => ({ getAccessToken: mocks.token }));
vi.mock("@/demo/mode", () => ({ getDataMode: mocks.mode }));
vi.mock("@/demo/store", () => ({
  readStore: async (key: string, fallback: unknown) => mocks.records.get(key) ?? fallback,
  writeStore: async (key: string, value: unknown) => { mocks.records.set(key, value); },
}));

beforeEach(() => {
  vi.resetAllMocks();
  mocks.records.clear();
  mocks.member.mockResolvedValue({ email: "jiwoo@answerfit.kr", nickname: "지우", role: "member" });
  mocks.mode.mockResolvedValue("mock");
  mocks.token.mockResolvedValue("member-token");
  vi.stubEnv("BACKEND_URL", undefined);
});

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

describe("알림 목록과 읽음 처리", () => {
  it("최신순으로 조회하며 읽음 상태가 다시 조회해도 유지된다", async () => {
    const before = await getNotificationInbox();
    expect(before.items.filter((item) => !item.readAt)).toHaveLength(2);
    expect(before.items.map((item) => item.id)).toEqual(["notification-1", "notification-2", "notification-3"]);
    await expect(markNotificationRead("notification-1")).resolves.toEqual({ ok: true });
    const after = await getNotificationInbox();
    expect(after.items[0].readAt).toEqual(expect.any(String));
    expect(after.items.filter((item) => !item.readAt)).toHaveLength(1);
    expect(after.items[1]).toEqual(before.items[1]);
    await markNotificationRead("notification-1");
    expect((await getNotificationInbox()).items[0].readAt).toBe(after.items[0].readAt);
    await markNotificationRead("notification-2");
    expect((await getNotificationInbox()).items.every((item) => item.readAt)).toBe(true);
  });

  it("다른 계정의 알림을 조회하거나 읽을 수 없다", async () => {
    await markNotificationRead("notification-1");
    mocks.member.mockResolvedValue({ email: "other@example.com", nickname: "다른 회원", role: "member" });
    await expect(getNotificationInbox()).resolves.toEqual({ items: [] });
    await expect(markNotificationRead("notification-2")).resolves.toMatchObject({ ok: false });
    mocks.member.mockResolvedValue({ email: "jiwoo@answerfit.kr", role: "member" });
    expect((await getNotificationInbox()).items[1].readAt).toBeNull();
  });

  it("미로그인 요청은 목록·읽음 처리 모두 인증 경계에서 막힌다", async () => {
    mocks.member.mockRejectedValue(new Error("LOGIN_REQUIRED"));
    await expect(getNotificationInbox()).rejects.toThrow("LOGIN_REQUIRED");
    await expect(markNotificationRead("notification-1")).rejects.toThrow("LOGIN_REQUIRED");
    expect(mocks.mode).not.toHaveBeenCalled();
    expect(mocks.records.size).toBe(0);
  });

  it("API 모드는 시연 알림이나 읽음 성공으로 대신하지 않는다", async () => {
    mocks.mode.mockResolvedValue("api");
    await expect(getNotificationInbox()).resolves.toMatchObject({ items: [], error: expect.any(String) });
    await expect(markNotificationRead("notification-1")).resolves.toMatchObject({ ok: false });
    expect(mocks.records.size).toBe(0);
  });

  it("서버 커서와 목록 밖 미읽음 개수, 읽음 서버 시각을 전달한다", async () => {
    mocks.mode.mockResolvedValue("api");
    vi.stubEnv("BACKEND_URL", "https://backend.example");
    const page = { items: [], unreadCount: 27, nextCursor: "second" };
    const receipt = { readAt: "2026-11-30T12:00:00Z", unreadCount: 26 };
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ success: true, data: page }))
      .mockResolvedValueOnce(Response.json({ success: true, data: receipt }));
    vi.stubGlobal("fetch", fetcher);

    await expect(getNotificationInbox("first+")).resolves.toEqual(page);
    await expect(markNotificationRead("40")).resolves.toEqual({ ok: true, ...receipt });
    expect(String(fetcher.mock.calls[0][0])).toBe("https://backend.example/api/v1/notifications?cursor=first%2B");
    expect(fetcher.mock.calls[0][1].headers.get("Authorization")).toBe("Bearer member-token");
    expect(String(fetcher.mock.calls[1][0])).toBe("https://backend.example/api/v1/notifications/40/read");
    expect(fetcher.mock.calls[1][1].method).toBe("PATCH");
  });
});

describe("알림 스트림 프록시", () => {
  it("쿠키의 토큰을 요청에만 쓰고 SSE와 취소 신호를 전달한다", async () => {
    mocks.mode.mockResolvedValue("api");
    vi.stubEnv("BACKEND_URL", "https://backend.example");
    const request = new Request("https://answerfit.example/api/notifications/stream");
    const fetcher = vi.fn().mockResolvedValue(new Response("event: ready\ndata:\n\n", {
      headers: { "content-type": "text/event-stream" },
    }));
    vi.stubGlobal("fetch", fetcher);

    const response = await stream(request);
    expect(await response.text()).toBe("event: ready\ndata:\n\n");
    expect(response.headers.get("Authorization")).toBeNull();
    expect(response.headers.get("X-Accel-Buffering")).toBe("no");
    const [url, options] = fetcher.mock.calls[0];
    expect(String(url)).toBe("https://backend.example/api/v1/notifications/stream");
    expect(options.headers.Authorization).toBe("Bearer member-token");
    expect(options.signal).toBe(request.signal);
    expect(options.redirect).toBe("error");
  });

  it("인증 거절은 연결을 끝내고 일시 장애는 재연결시킨다", async () => {
    mocks.mode.mockResolvedValue("api");
    vi.stubEnv("BACKEND_URL", "https://backend.example");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(new Response(null, { status: 403 }))
      .mockResolvedValueOnce(new Response(null, { status: 503 })));
    const url = "https://answerfit.example/api/notifications/stream";
    expect((await stream(new Request(url))).status).toBe(204);
    const retry = await stream(new Request(url));
    expect(retry.status).toBe(200);
    expect(await retry.text()).toBe("retry: 5000\n\n");
  });
});

describe("표시와 이동 주소", () => {
  it("원본을 바꾸지 않고 시간대가 다른 발생 시각도 최신순으로 정렬한다", () => {
    const base: Notification = { id: "old", content: "알림", href: "/my", readAt: null, createdAt: "2026-11-30T09:00:00+09:00" };
    const items = [base, { ...base, id: "new", createdAt: "2026-11-30T01:00:00Z" }];
    expect(newestFirst(items).map((item) => item.id)).toEqual(["new", "old"]);
    expect(items[0].id).toBe("old");
    expect(notificationTime(base.createdAt)).toContain("09:00");
  });

  it.each(["https://example.com", "//example.com", "javascript:alert(1)", "/\\example.com", "/\n/example.com"])("외부·비정상 주소 %s를 차단한다", (href) => {
    expect(notificationHref(href)).toBe("/my");
  });

  it("관련 페이지의 쿼리와 앵커를 유지한다", () => {
    expect(notificationHref("/archive/12?from=notification#answer")).toBe("/archive/12?from=notification#answer");
  });
});
