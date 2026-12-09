import { NextResponse, type NextRequest } from "next/server";
import { finishSocialLogin } from "@/features/auth/api";
import { landing } from "@/features/auth/landing";
import { isSocialProvider } from "@/features/auth/social";

/** 제공자가 인가 코드를 들고 돌아오는 곳(/auth/kakao·google·github/callback). 제공자 앱에 등록한 Redirect URI와 같아야 한다 */
export async function GET(request: NextRequest, { params }: { params: Promise<{ provider: string }> }) {
  const { provider } = await params;
  if (!isSocialProvider(provider)) return new NextResponse(null, { status: 404 });
  const result = await finishSocialLogin(provider, request.nextUrl.searchParams);
  const base = process.env.SITE_URL ?? request.url;
  if (result.ok) return NextResponse.redirect(new URL(await landing(result.next), base));
  if (result.link) {
    const url = new URL("/my/settings", base);
    url.searchParams.set("linkError", result.error);
    return NextResponse.redirect(url);
  }
  const url = new URL("/login", base);
  url.searchParams.set("error", result.error);
  if (result.next !== "/") url.searchParams.set("next", result.next);
  return NextResponse.redirect(url);
}
