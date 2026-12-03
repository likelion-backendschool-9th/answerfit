import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { GET, HEAD } from "@/app/api/members/me/profile/photo/route";
const mock = vi.hoisted(() => ({ token: vi.fn(), fetch: vi.fn<typeof fetch>() }));
vi.mock("server-only", () => ({}));
vi.mock("@/demo/mode", () => ({ getDataMode: async () => "api", isSwitchable: () => true }));
vi.mock("@/features/session/session", () => ({ getAccessToken: mock.token, getSession: vi.fn() }));
beforeEach(() => {
  vi.resetAllMocks(); mock.token.mockResolvedValue("private-token");
  vi.stubGlobal("fetch", mock.fetch); vi.stubEnv("BACKEND_URL", "http://backend.test");
});
afterEach(() => { vi.unstubAllGlobals(); vi.unstubAllEnvs(); });
it("쿼리의 사진 키와 무관하게 본인 사진 경로만 인증해서 프록시한다", async () => {
  mock.fetch.mockResolvedValue(new Response(new Uint8Array([1, 2]), { headers: { "Content-Type": "image/png" } }));
  const response = await GET(new Request("http://frontend.test/api/members/me/profile/photo?v=other-key"));
  expect(response.status).toBe(200);
  expect([...new Uint8Array(await response.arrayBuffer())]).toEqual([1, 2]);
  expect(mock.fetch.mock.calls[0][0]?.toString()).toBe("http://backend.test/api/v1/members/me/profile/photo?v=other-key");
  expect(new Headers(mock.fetch.mock.calls[0][1]?.headers).get("Authorization")).toBe("Bearer private-token");
  expect(response.headers.get("Cache-Control")).toBe("private, no-store");
  expect(response.headers.get("X-Content-Type-Options")).toBe("nosniff");
  expect(response.headers.get("Authorization")).toBeNull();
});
it("토큰 없는 사진 요청은 백엔드로 보내지 않는다", async () => {
  mock.token.mockResolvedValue(undefined);
  expect((await GET(new Request("http://frontend.test/api/members/me/profile/photo"))).status).toBe(401);
  expect(mock.fetch).not.toHaveBeenCalled();
});
it("사진이 없다는 204도 유지한다", async () => {
  mock.fetch.mockResolvedValue(new Response(null, { status: 204 }));
  expect((await GET(new Request("http://frontend.test/api/members/me/profile/photo"))).status).toBe(204);
});

it("사진의 비공개 캐시 정책만 브라우저에 전달한다", async () => {
  mock.fetch.mockResolvedValue(new Response(new Uint8Array([1]), { headers: { "Cache-Control": "private, max-age=300, immutable" } }));
  expect((await GET(new Request("http://frontend.test/api/members/me/profile/photo?v=current"))).headers.get("Cache-Control")).toBe("private, max-age=300, immutable");
  mock.fetch.mockResolvedValue(new Response(null, { status: 401, headers: { "Cache-Control": "private, max-age=300" } }));
  expect((await GET(new Request("http://frontend.test/api/members/me/profile/photo?v=current"))).headers.get("Cache-Control")).toContain("no-store");
});
it("Origin 없는 HEAD도 인증된 읽기로 전달하고 본문은 비운다", async () => {
  mock.fetch.mockResolvedValue(new Response(null, { headers: { "Content-Type": "image/png", "Cache-Control": "private, max-age=300, immutable" } }));
  const response = await HEAD(new Request("http://frontend.test/api/members/me/profile/photo?v=current", { method: "HEAD" }));
  expect(response.status).toBe(200);
  expect(mock.fetch.mock.calls[0][1]?.method).toBe("HEAD");
  expect(await response.text()).toBe("");
  expect(response.headers.get("Cache-Control")).toContain("max-age=300");
});
