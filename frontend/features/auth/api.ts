import "server-only";
import { setDemoLink } from "@/demo/member";
import { randomUUID } from "node:crypto";
import { cookies } from "next/headers";
import { demoSuspensionMessage } from "@/demo/members";
import { addDemoMember, demoSocialMember, findDemoMember, isDemoEmailTaken, isDemoNicknameTaken } from "@/demo/auth";
import { getDataMode, isSwitchable } from "@/demo/mode";
import { DEMO_ADMIN } from "@/demo/session";
import { safeNextPath } from "@/lib/next-path";
import { endSession, getAccessToken, getSession, startSession } from "@/features/session/session";
import { ApiError, ApiNotConnectedError, callBackend } from "@/lib/backend-http";
import { decodeSocialLoginCookie, encodeNotice, encodeSocialLoginCookie, isSocialLoginError, noticeFor, readSocialCallback, SOCIAL_LOGIN_MESSAGES, SOCIAL_LOGIN_PROVIDERS, socialAuthorizeUrl, socialCallbackPath, socialErrorOf, socialLoginMessage, socialRedirectUri, type SocialLoginError } from "./social";
import type { LoginInput, SignupInput, SocialProvider } from "./types";

type TokenResponse = { accessToken: string };

/** 이용이 정지된 회원은 로그인할 수 없다 */
async function rejectSuspended(email: string) {
  const message = await demoSuspensionMessage(email);
  if (message) throw new ApiError(403, "SUSPENDED", message);
}

/** 맞지 않으면 false. 이메일과 비밀번호 중 무엇이 틀렸는지는 알려 주지 않는다 */
export async function login({ email, password, remember }: LoginInput): Promise<boolean> {
  if ((await getDataMode()) === "mock") {
    const member = await findDemoMember(email, password);
    if (!member) return false;
    await rejectSuspended(member.email);
    await startSession({ demo: member }, remember);
    return true;
  }
  try {
    const { accessToken } = await callBackend<TokenResponse>("/api/v1/auth/login", { method: "POST", body: { email, password } });
    await startSession({ accessToken }, remember);
    return true;
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return false;
    throw error;
  }
}

/** 목업은 바로 로그인한다. 실제 소셜 로그인은 제공자의 동의 화면 주소를 돌려준다 */
export async function loginWithSocial(provider: SocialProvider, next: unknown): Promise<string | undefined> {
  if ((await getDataMode()) === "mock") {
    const member = demoSocialMember();
    await rejectSuspended(member.email);
    await startSession({ demo: member }, false);
    return undefined;
  }
  return startSocialLogin(provider, safeNextPath(next));
}

const SOCIAL_COOKIE = "social-login";
const NOTICE_COOKIE = "login-notice";
const LINK_NOTICE_COOKIE = "social-link-notice";
// http로 여는 로컬·테스트 서버만 secure를 끈다. 환경을 모르면 운영으로 본다
const cookieBase = () => ({ httpOnly: true, sameSite: "lax" as const, secure: !isSwitchable() });

function socialConfig(provider: SocialProvider) {
  const clientId = process.env[SOCIAL_LOGIN_PROVIDERS[provider].clientIdEnv];
  const siteUrl = process.env.SITE_URL;
  if (!clientId || !siteUrl) throw new ApiError(503, "SOCIAL_NOT_CONFIGURED", socialLoginMessage("SOCIAL_NOT_CONFIGURED", provider) ?? SOCIAL_LOGIN_MESSAGES.SOCIAL_NOT_CONFIGURED);
  return { clientId, redirectUri: socialRedirectUri(provider, siteUrl) };
}

/** state를 쿠키에 남기고 동의 화면 주소를 만든다. 쿠키는 그 제공자의 콜백 주소에만 보낸다 */
async function startSocialLogin(provider: SocialProvider, next: string, linkEmail?: string) {
  const { clientId, redirectUri } = socialConfig(provider);
  const state = randomUUID();
  (await cookies()).set(SOCIAL_COOKIE, encodeSocialLoginCookie({ state, next, ...(linkEmail ? { linkEmail } : {}) }), { ...cookieBase(), path: socialCallbackPath(provider), maxAge: 60 * 10 });
  return socialAuthorizeUrl(provider, { clientId, redirectUri, state });
}

export async function startSocialLink(provider: SocialProvider) {
  const session = await getSession();
  if (!session) throw new ApiError(401, undefined, "로그인이 필요해요.");
  if (await getDataMode() === "mock") return setDemoLink(provider, true);
  return startSocialLogin(provider, "/my/settings", session.email);
}

export type SocialLoginResult = { ok: true; next: string } | { ok: false; error: SocialLoginError; next: string; link?: true };

/** 콜백에서 부른다. 실패 안내는 로그인·계정 연결을 시작한 화면에 남긴다. */
export async function finishSocialLogin(provider: SocialProvider, params: URLSearchParams): Promise<SocialLoginResult> {
  const jar = await cookies();
  const path = socialCallbackPath(provider);
  const saved = decodeSocialLoginCookie(jar.get(SOCIAL_COOKIE)?.value);
  const callback = readSocialCallback(params, jar.get(SOCIAL_COOKIE)?.value);
  jar.delete({ name: SOCIAL_COOKIE, path });
  // 정지 사유처럼 백엔드가 쓴 문장이나 제공자 이름이 들어간 문장은 주소에 넣지 않고 짧은 쿠키로 넘긴다
  const linking = Boolean(saved?.linkEmail);
  const fail = (error: SocialLoginError, message?: string): SocialLoginResult => {
    const detail = message ?? (linking
      ? error === "CANCELLED" ? "계정 연결을 취소했어요." : "계정을 연결하지 못했어요. 다시 시도해 주세요."
      : socialLoginMessage(error, provider));
    if (detail) jar.set(linking ? LINK_NOTICE_COOKIE : NOTICE_COOKIE, encodeNotice(error, detail), {
      ...cookieBase(), path: linking ? "/my/settings" : "/login", maxAge: 60,
    });
    return { ok: false, error, next: linking ? "/my/settings" : callback.next, ...(linking ? { link: true } : {}) };
  };
  if (!callback.ok) return fail(callback.error);
  try {
    const { redirectUri } = socialConfig(provider);
    if (saved?.linkEmail) {
      const session = await getSession();
      if (!session || session.email !== saved.linkEmail) return fail("STATE_MISMATCH");
      await callBackend(`/api/v1/members/me/links/${provider}`, { method: "PUT", token: await getAccessToken(), body: { code: callback.code, redirectUri } });
      return { ok: true, next: "/my/settings" };
    }
    const { accessToken } = await callBackend<TokenResponse>(`/api/v1/auth/social/${provider}`, { method: "POST", body: { code: callback.code, redirectUri } });
    await startSession({ accessToken }, false);
    return { ok: true, next: callback.next };
  } catch (error) {
    if (error instanceof ApiNotConnectedError) return fail("API_NOT_CONNECTED");
    if (!(error instanceof ApiError)) throw error;
    return fail(socialErrorOf(error.code), error.message);
  }
}

/**
 * 정지된 회원을 로그아웃시킨다. 백엔드가 쓴 정지 안내(사유·해제일)를 로그인 화면용 쿠키로 남긴다.
 * 백엔드가 정지라고 답할 때만 지운다. 외부 링크로 이 주소를 열게 해 아무 회원이나 로그아웃시키지 못하게 한다
 */
export async function endSuspendedSession(): Promise<boolean> {
  const token = await getAccessToken();
  if (!token) return false;
  try {
    await callBackend("/api/v1/members/me", { token });
    return false;
  } catch (error) {
    if (!(error instanceof ApiError) || socialErrorOf(error.code) !== "SUSPENDED") return false;
    (await cookies()).set(NOTICE_COOKIE, encodeNotice("SUSPENDED", error.message), { ...cookieBase(), path: "/login", maxAge: 60 });
  }
  await endSession();
  return true;
}

/** 로그인 화면에 보일 소셜 로그인 안내. 백엔드가 남긴 문장이 있으면 그것을 쓴다 */
export async function socialLoginNotice(error: unknown): Promise<string | undefined> {
  if (!isSocialLoginError(error)) return undefined;
  return noticeFor(error, (await cookies()).get(NOTICE_COOKIE)?.value);
}

/** 계정 연결 실패는 로그인 안내와 분리해 설정 화면에서 표시한다. */
export async function socialLinkNotice(error: unknown): Promise<string | undefined> {
  if (!isSocialLoginError(error)) return undefined;
  const saved = (await cookies()).get(LINK_NOTICE_COOKIE)?.value;
  return saved ? noticeFor(error, saved) : undefined;
}

export async function isEmailTaken(email: string): Promise<boolean> {
  if ((await getDataMode()) === "mock") return isDemoEmailTaken(email);
  const { available } = await callBackend<{ available: boolean }>(`/api/v1/auth/email-availability?email=${encodeURIComponent(email)}`);
  return !available;
}

export async function isNicknameTaken(nickname: string): Promise<boolean> {
  if ((await getDataMode()) === "mock") return isDemoNicknameTaken(nickname);
  const query = new URLSearchParams({ nickname });
  const result = await callBackend<{ available?: unknown } | null>(
    `/api/v1/auth/nickname-available?${query}`,
  );
  const available = result?.available;
  if (typeof available !== "boolean") {
    throw new ApiError(502, undefined, "닉네임 사용 가능 여부를 확인하지 못했어요.");
  }
  return !available;
}

export async function signup({ email, password, nickname, photo, consents }: SignupInput): Promise<boolean> {
  if ((await getDataMode()) === "mock") {
    await startSession({ demo: await addDemoMember(email, nickname) }, false);
    return true;
  }
  const form = new FormData();
  form.set("email", email);
  form.set("password", password);
  form.set("nickname", nickname);
  for (const [name, accepted] of Object.entries(consents)) form.set(name, String(accepted));
  if (photo) form.set("photo", photo);
  await callBackend<null>("/api/v1/auth/signup", { method: "POST", body: form });
  return false;
}

/** 운영 배포 전 삭제 (#69): DEV_ADMIN_LOGIN=true일 때만 버튼을 보이고 로그인시킨다. 기본은 꺼짐 */
export const isDevAdminLoginEnabled = () => process.env.DEV_ADMIN_LOGIN === "true";

/** 운영 배포 전 삭제 (#69): 누르면 시연 관리자로 로그인한다. 목업은 목업의 관리자로 로그인한다 */
export async function loginAsDevAdmin() {
  if (!isDevAdminLoginEnabled()) throw new ApiError(404, "NOT_FOUND", "임시 관리자 로그인이 꺼져 있어요.");
  if ((await getDataMode()) === "mock") return startSession({ demo: DEMO_ADMIN }, false);
  const { accessToken } = await callBackend<TokenResponse>("/api/v1/auth/dev/admin", { method: "POST" });
  await startSession({ accessToken }, false);
}

/** 이 브라우저의 세션만 지운다. 서버 토큰을 무효로 만드는 API는 미확정 */
export async function logout() {
  await endSession();
}
