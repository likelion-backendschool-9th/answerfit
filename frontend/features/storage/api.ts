import "server-only";
import { getDataMode } from "@/demo/mode";
import { getAccessToken, getSession } from "@/features/session/session";
import { proxyFile } from "@/lib/file-proxy";

export const validFileId = (id: string) => /^[1-9][0-9]{0,18}$/.test(id) && BigInt(id) <= BigInt("9223372036854775807");

export async function fileRequest(request: Request, path: string, demoVideo = false) {
  if (request.method !== "GET" && request.headers.get("origin") !== new URL(request.url).origin)
    return Response.json({ error: { detail: "허용되지 않은 요청이에요." } }, { status: 403 });
  if ((await getDataMode()) === "mock") {
    if (!(await getSession())) return new Response(null, { status: 401 });
    if (demoVideo && request.method !== "GET") return new Response(null, { status: 204 });
    return Response.json({ error: { detail: "파일 등록과 원본 내려받기는 개발 모드(실제 API)에서 사용할 수 있어요." } }, { status: 409 });
  }
  const token = await getAccessToken();
  if (!token) return Response.json({ error: { detail: "로그인이 필요해요." } }, { status: 401 });
  return proxyFile(request, path, token);
}
