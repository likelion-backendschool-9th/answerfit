import { beforeEach, afterEach, expect, it, vi } from "vitest";
import { NextRequest } from "next/server";
import { finishSocialLogin, socialLinkNotice } from "@/features/auth/api";
import { GET } from "@/app/(site)/auth/[provider]/callback/route";
import { encodeSocialLoginCookie } from "@/features/auth/social";
import { ApiError } from "@/lib/backend-http";

const mock = vi.hoisted(() => ({ values: new Map<string, string>(), set: vi.fn(), backend: vi.fn(), session: vi.fn(), start: vi.fn() }));
vi.mock("server-only", () => ({}));
vi.mock("next/headers", () => ({ cookies: async () => ({
  get: (name: string) => mock.values.has(name) ? { value: mock.values.get(name) } : undefined,
  set: (name: string, value: string, options: unknown) => { mock.values.set(name, value); mock.set(name, value, options); },
  delete: ({ name }: { name: string }) => mock.values.delete(name),
}) }));
vi.mock("next/cache", () => ({ refresh: vi.fn(), revalidatePath: vi.fn() }));
vi.mock("@/demo/mode", () => ({ getDataMode: async () => "api", isSwitchable: () => true }));
vi.mock("@/features/session/session", () => ({ getSession: mock.session, getAccessToken: async () => "private-token", startSession: mock.start, endSession: vi.fn() }));
vi.mock("@/lib/backend-http", async (original) => ({ ...await original<typeof import("@/lib/backend-http")>(), callBackend: mock.backend }));
const state = "valid-state-at-least-sixteen";
beforeEach(() => {
  vi.resetAllMocks(); mock.values.clear();
  vi.stubEnv("SITE_URL", "http://localhost:3000"); vi.stubEnv("GITHUB_CLIENT_ID", "client-id");
  mock.session.mockResolvedValue({ email: "member@example.test", role: "user" });
  mock.values.set("social-login", encodeSocialLoginCookie({ state, next: "/my/settings", linkEmail: "member@example.test" }));
});
afterEach(() => vi.unstubAllEnvs());

it("연결 충돌은 계정 설정으로 복귀하고 서버 문구를 전용 쿠키로 전달한다", async () => {
  mock.backend.mockRejectedValue(new ApiError(403, "BACKEND-SECURITY-102", "이미 다른 회원에게 연결된 계정이에요."));
  const response = await GET(new NextRequest(`http://localhost:3000/auth/github/callback?code=code&state=${state}`), { params: Promise.resolve({ provider: "github" }) });
  expect(response.headers.get("location")).toBe("http://localhost:3000/my/settings?linkError=SOCIAL_AUTH_FAILED");
  expect(await socialLinkNotice("SOCIAL_AUTH_FAILED")).toBe("이미 다른 회원에게 연결된 계정이에요.");
  expect(mock.set).toHaveBeenCalledWith("social-link-notice", expect.any(String), expect.objectContaining({ path: "/my/settings", httpOnly: true }));
  expect(mock.start).not.toHaveBeenCalled();
});
it.each([`error=access_denied&state=${state}`, "code=code&state=wrong-state"])("연결 취소와 state 오류도 로그인 화면으로 보내지 않는다", async (params) => {
  const result = await finishSocialLogin("github", new URLSearchParams(params));
  expect(result).toMatchObject({ ok: false, link: true, next: "/my/settings" });
  expect(mock.backend).not.toHaveBeenCalled();
});
it("일반 소셜 로그인 실패는 기존 로그인 화면으로 보낸다", async () => {
  mock.values.set("social-login", encodeSocialLoginCookie({ state, next: "/archive" }));
  mock.backend.mockRejectedValue(new ApiError(400, "BACKEND-INFRA-101", "인증 실패"));
  const response = await GET(new NextRequest(`http://localhost:3000/auth/github/callback?code=code&state=${state}`), { params: Promise.resolve({ provider: "github" }) });
  expect(response.headers.get("location")).toBe("http://localhost:3000/login?error=SOCIAL_AUTH_FAILED&next=%2Farchive");
});
it("연결 도중 회원이 바뀌면 연결하지 않고 설정 화면에 오류를 전달한다", async () => {
  mock.session.mockResolvedValue({ email: "other@example.test" });
  expect(await finishSocialLogin("github", new URLSearchParams({ code: "code", state }))).toMatchObject({ ok: false, error: "STATE_MISMATCH", link: true });
  expect(mock.backend).not.toHaveBeenCalled();
});

it("전용 안내 쿠키가 만료되면 연결 실패 문구를 반복해서 표시하지 않는다", async () => {
  expect(await socialLinkNotice("SOCIAL_AUTH_FAILED")).toBeUndefined();
});
