import { fileRequest } from "@/features/storage/api";

/** 버전은 캐시 검증용이며 조회 대상은 항상 현재 회원이다. */
export function GET(request: Request) {
  const version = new URL(request.url).searchParams.get("v");
  const query = version ? `?v=${encodeURIComponent(version)}` : "";
  return fileRequest(request, `/api/v1/members/me/profile/photo${query}`, false, true);
}

export const HEAD = GET;
