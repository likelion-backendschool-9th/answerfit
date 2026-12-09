import "server-only";
import { getDataMode, isSwitchable } from "@/demo/mode";
import { getAccessToken, getSession } from "@/features/session/session";
import { proxyFile } from "@/lib/file-proxy";

export const validFileId = (id: string) => /^[1-9][0-9]{0,18}$/.test(id) && BigInt(id) <= BigInt("9223372036854775807");

/** 운영은 공개 사이트 주소를 신뢰하고, 로컬만 실제 요청 Host를 사용한다. */
function expectedOrigin(request: Request): string | undefined {
  if (isSwitchable()) {
    const origin = new URL(request.url);
    // Next 개발 서버는 내부 URL의 호스트를 localhost로 재작성할 수 있다.
    const host = request.headers.get("host");
    if (host) origin.host = host;
    return origin.origin;
  }
  try {
    const site = new URL(process.env.SITE_URL ?? "");
    if (["http:", "https:"].includes(site.protocol) && !site.username && !site.password) return site.origin;
  } catch { /* 잘못된 운영 설정에서는 요청 헤더로 출처를 대체하지 않는다. */ }
  return undefined;
}

export async function fileRequest(request: Request, path: string, demoVideo = false, privateCache = false) {
  if (request.method !== "GET" && request.method !== "HEAD") {
    const origin = expectedOrigin(request);
    if (!origin) return Response.json({ error: { detail: "파일 업로드가 아직 설정되지 않았어요. 잠시 후 다시 시도해 주세요." } }, { status: 503 });
    if (request.headers.get("origin") !== origin)
      return Response.json({ error: { detail: "허용되지 않은 요청이에요." } }, { status: 403 });
  }
  if ((await getDataMode()) === "mock") {
    if (!(await getSession())) return new Response(null, { status: 401 });
    if (demoVideo && request.method !== "GET") return new Response(null, { status: 204 });
    return Response.json({ error: { detail: "파일 등록과 원본 내려받기는 개발 모드(실제 API)에서 사용할 수 있어요." } }, { status: 409 });
  }
  const token = await getAccessToken();
  if (!token) return Response.json({ error: { detail: "로그인이 필요해요." } }, { status: 401 });
  return proxyFile(request, path, token, privateCache);
}
