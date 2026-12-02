import { NextResponse, type NextRequest } from "next/server";
import { endSuspendedSession } from "@/features/auth/api";

/**
 * 이용 정지된 회원이 오는 곳. 세션을 지우고 로그인 화면에 정지 사유를 보인다. 화면을 그리는 중에는 쿠키를 지울 수 없어 라우트로 둔다.
 * 정지가 아니면 아무것도 지우지 않고 홈으로 보낸다
 */
export async function GET(request: NextRequest) {
  const base = process.env.SITE_URL ?? request.url;
  if (!(await endSuspendedSession())) return NextResponse.redirect(new URL("/", base));
  const url = new URL("/login", base);
  url.searchParams.set("error", "SUSPENDED");
  return NextResponse.redirect(url);
}
