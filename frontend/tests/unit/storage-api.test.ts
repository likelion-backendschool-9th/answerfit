import { beforeEach, afterEach, expect, it, vi } from "vitest";
import { fileRequest, validFileId } from "@/features/storage/api";
const mock = vi.hoisted(() => ({ mode: vi.fn(), switchable: vi.fn(), token: vi.fn(), session: vi.fn(), fetch: vi.fn<typeof fetch>() }));
vi.mock("server-only", () => ({}));
vi.mock("@/demo/mode", () => ({ getDataMode: mock.mode, isSwitchable: mock.switchable }));
vi.mock("@/features/session/session", () => ({ getAccessToken: mock.token, getSession: mock.session }));
beforeEach(() => {
  vi.resetAllMocks(); vi.stubGlobal("fetch", mock.fetch); vi.stubEnv("BACKEND_URL", "http://backend.test");
  vi.stubEnv("SITE_URL", ""); mock.switchable.mockReturnValue(true);
  mock.mode.mockResolvedValue("api"); mock.token.mockResolvedValue("private-token");
});
afterEach(() => { vi.unstubAllGlobals(); vi.unstubAllEnvs(); });
it.each([["0", false], ["01", false], ["1", true], ["9223372036854775807", true], ["9223372036854775808", false], ["../1", false]])("원본 ID %s 경계를 검사한다", (id, valid) => expect(validFileId(String(id))).toBe(valid));
it("쿠키 인증을 쓰는 변경 요청의 다른 origin과 누락된 origin을 거절한다", async () => {
  for (const origin of [undefined, "https://other.test"]) {
    const request = new Request("http://frontend.test/api/document-groups", { method: "POST", headers: origin ? { origin } : {} });
    expect((await fileRequest(request, "/api/v1/document-groups")).status).toBe(403);
  }
  expect(mock.fetch).not.toHaveBeenCalled();
});
it("토큰 없는 다운로드는 백엔드에 보내지 않는다", async () => {
  mock.token.mockResolvedValue(undefined);
  expect((await fileRequest(new Request("http://frontend.test/download"), "/api/v1/documents/1/download")).status).toBe(401);
  expect(mock.fetch).not.toHaveBeenCalled();
});
it("Range와 바이너리 및 오류 상태를 보존하고 토큰은 응답에 노출하지 않는다", async () => {
  mock.fetch.mockResolvedValue(new Response(new Uint8Array([1, 2, 3]), { status: 206, headers: { "Content-Type": "video/webm", "Content-Range": "bytes 1-3/10", "Content-Length": "3", "Accept-Ranges": "bytes" } }));
  const response = await fileRequest(new Request("http://frontend.test/video", { headers: { Range: "bytes=1-3", Cookie: "sensitive-cookie" } }), "/api/v1/interviews/1/questions/2/video");
  expect(response.status).toBe(206); expect(response.headers.get("content-range")).toBe("bytes 1-3/10");
  expect(new Uint8Array(await response.arrayBuffer())).toEqual(new Uint8Array([1, 2, 3]));
  const headers = new Headers(mock.fetch.mock.calls[0][1]?.headers);
  expect(headers.get("Authorization")).toBe("Bearer private-token"); expect(headers.get("Cookie")).toBeNull();
  expect(response.headers.get("Authorization")).toBeNull(); expect(response.headers.get("Cache-Control")).toBe("private, no-store");
});
it("미연동을 목업 파일로 대신하지 않는다", async () => {
  mock.fetch.mockRejectedValue(new Error("offline"));
  const response = await fileRequest(new Request("http://frontend.test/file"), "/api/v1/documents/1/download");
  expect(response.status).toBe(503); expect(await response.text()).toContain("다시 시도");
});
it("시연 모드 영상 저장은 백엔드 없이 로컬 원본을 유지한다", async () => {
  mock.mode.mockResolvedValue("mock"); mock.session.mockResolvedValue({ role: "member" });
  expect((await fileRequest(new Request("http://frontend.test/video", { method: "PUT", headers: { Origin: "http://frontend.test" } }), "/video", true)).status).toBe(204);
  expect(mock.fetch).not.toHaveBeenCalled();
});
it("개발 서버 내부 URL과 달라도 실제 Host와 같은 출처의 등록을 허용한다", async () => {
  mock.fetch.mockResolvedValue(new Response(null, { status: 201 }));
  const request = new Request("http://localhost:18801/api/document-groups", {
    method: "POST", headers: { Host: "127.0.0.1:18801", Origin: "http://127.0.0.1:18801" },
  });
  expect((await fileRequest(request, "/api/v1/document-groups")).status).toBe(201);
});
it.each(["http://other.test:18801", "http://127.0.0.1:18802", "https://127.0.0.1:18801"])("실제 Host와 다른 출처 %s는 계속 차단한다", async (origin) => {
  const request = new Request("http://localhost:18801/api/document-groups", {
    method: "POST", headers: { Host: "127.0.0.1:18801", Origin: origin, "X-Forwarded-Host": "other.test:18801" },
  });
  expect((await fileRequest(request, "/api/v1/document-groups")).status).toBe(403);
  expect(mock.fetch).not.toHaveBeenCalled();
});

it.each(["POST", "PUT"])("운영 TLS 프록시 뒤의 %s는 SITE_URL의 HTTPS 출처를 허용한다", async (method) => {
  mock.switchable.mockReturnValue(false);
  vi.stubEnv("SITE_URL", "https://answerfit.test/base/");
  mock.fetch.mockResolvedValue(new Response(null, { status: 201 }));
  const request = new Request("http://internal:3000/api/document-groups", {
    method, headers: { Host: "internal:3000", Origin: "https://answerfit.test" },
  });
  expect((await fileRequest(request, "/api/v1/document-groups")).status).toBe(201);
});
it.each([undefined, "null", "http://answerfit.test", "https://other.test", "https://answerfit.test:444"])("운영의 다른 출처 %s는 Host·전달 헤더로 허용하지 않는다", async (origin) => {
  mock.switchable.mockReturnValue(false);
  vi.stubEnv("SITE_URL", "https://answerfit.test");
  const request = new Request("http://internal:3000/api/document-groups", {
    method: "POST", headers: { Host: "other.test", "X-Forwarded-Host": "other.test", "X-Forwarded-Proto": "https", ...(origin ? { Origin: origin } : {}) },
  });
  expect((await fileRequest(request, "/api/v1/document-groups")).status).toBe(403);
  expect(mock.fetch).not.toHaveBeenCalled();
});
it.each(["", "not-a-url", "ftp://answerfit.test", "https://user:secret@answerfit.test"])("운영 SITE_URL 설정 %s가 잘못되면 업로드를 차단한다", async (site) => {
  mock.switchable.mockReturnValue(false);
  vi.stubEnv("SITE_URL", site);
  const request = new Request("http://internal:3000/api/document-groups", { method: "POST", headers: { Origin: "http://internal:3000" } });
  expect((await fileRequest(request, "/api/v1/document-groups")).status).toBe(503);
  expect(mock.fetch).not.toHaveBeenCalled();
});
it("로컬은 운영 SITE_URL과 달라도 기존 실제 Host 출처를 허용한다", async () => {
  vi.stubEnv("SITE_URL", "https://answerfit.test");
  mock.fetch.mockResolvedValue(new Response(null, { status: 201 }));
  const request = new Request("http://localhost:18801/api/document-groups", { method: "POST", headers: { Host: "127.0.0.1:18801", Origin: "http://127.0.0.1:18801" } });
  expect((await fileRequest(request, "/api/v1/document-groups")).status).toBe(201);
});
it("운영 SITE_URL 미설정이어도 인증된 GET 다운로드는 유지한다", async () => {
  mock.switchable.mockReturnValue(false);
  mock.fetch.mockResolvedValue(new Response("original"));
  const response = await fileRequest(new Request("http://internal:3000/download"), "/api/v1/documents/1/download");
  expect(response.status).toBe(200);
  expect(await response.text()).toBe("original");
});
