import { safeNextPath } from "@/lib/next-path";
import { SOCIAL_PROVIDERS, type SocialProvider } from "./types";

/** docs/frontend/user/login.md. 서버와 테스트가 함께 쓰는 순수 함수 */

/** 제공자별 동의 화면 주소와 키 이름. 키는 서버 환경 변수에서 읽는다 */
export const SOCIAL_LOGIN_PROVIDERS: Record<SocialProvider, { name: string; authorizeUrl: string; clientIdEnv: string; params: Record<string, string> }> = {
  kakao: {
    name: "카카오",
    authorizeUrl: "https://kauth.kakao.com/oauth/authorize",
    clientIdEnv: "KAKAO_CLIENT_ID",
    params: { response_type: "code" },
  },
  google: {
    name: "구글",
    authorizeUrl: "https://accounts.google.com/o/oauth2/v2/auth",
    clientIdEnv: "GOOGLE_CLIENT_ID",
    params: { response_type: "code", scope: "openid email profile" },
  },
  github: {
    name: "GitHub",
    authorizeUrl: "https://github.com/login/oauth/authorize",
    clientIdEnv: "GITHUB_CLIENT_ID",
    // 비공개 이메일도 받으려면 user:email이 필요하다
    params: { scope: "read:user user:email" },
  },
};

export function isSocialProvider(value: unknown): value is SocialProvider {
  return typeof value === "string" && (SOCIAL_PROVIDERS as readonly string[]).includes(value);
}

/** 로그인 화면이 아는 실패 코드. 백엔드 코드(docs/backend/user/social-login.md)와 프론트에서 정한 코드를 함께 쓴다 */
export const SOCIAL_LOGIN_MESSAGES = {
  CANCELLED: "로그인을 취소했어요.",
  STATE_MISMATCH: "로그인 요청이 만료됐어요. 다시 시도해 주세요.",
  SOCIAL_AUTH_FAILED: "소셜 로그인 인증에 실패했어요. 다시 시도해 주세요.",
  SOCIAL_UNAVAILABLE: "소셜 로그인 서버와 연결하지 못했어요. 잠시 뒤 다시 시도해 주세요.",
  SOCIAL_NOT_CONFIGURED: "소셜 로그인이 아직 설정되지 않았어요.",
  EMAIL_NOT_VERIFIED: "소셜 계정의 이메일 인증을 마친 뒤 다시 시도해 주세요.",
  EMAIL_ALREADY_REGISTERED: "이메일로 가입한 계정이에요. 이메일로 로그인해 주세요.",
  SUSPENDED: "이용이 정지된 계정이에요.",
  WITHDRAWN: "탈퇴한 계정이에요.",
  API_NOT_CONNECTED: "아직 연동되지 않은 API예요.",
} as const;
export type SocialLoginError = keyof typeof SOCIAL_LOGIN_MESSAGES;

/** 제공자 이름을 넣어 쓰는 안내. 백엔드도 같은 문장을 detail로 보낸다 */
const PROVIDER_MESSAGES: Partial<Record<SocialLoginError, (name: string) => string>> = {
  CANCELLED: (name) => `${name} 로그인을 취소했어요.`,
  SOCIAL_AUTH_FAILED: (name) => `${name} 인증에 실패했어요. 다시 시도해 주세요.`,
  SOCIAL_UNAVAILABLE: (name) => `${name} 서버와 연결하지 못했어요. 잠시 뒤 다시 시도해 주세요.`,
  SOCIAL_NOT_CONFIGURED: (name) => `${name} 로그인이 아직 설정되지 않았어요.`,
  EMAIL_NOT_VERIFIED: (name) => `${name} 계정의 이메일 인증을 마친 뒤 다시 시도해 주세요.`,
};

export function isSocialLoginError(code: unknown): code is SocialLoginError {
  return typeof code === "string" && Object.hasOwn(SOCIAL_LOGIN_MESSAGES, code);
}

/** 백엔드 ErrorCode(docs/api-response.md) → 로그인 화면 안내 코드 */
const BACKEND_ERRORS: Record<string, SocialLoginError> = {
  "BACKEND-BUSINESS-108": "EMAIL_NOT_VERIFIED",
  "BACKEND-BUSINESS-109": "EMAIL_ALREADY_REGISTERED",
  "BACKEND-BUSINESS-110": "SUSPENDED",
  "BACKEND-BUSINESS-111": "WITHDRAWN",
  "BACKEND-INFRA-101": "SOCIAL_AUTH_FAILED",
  "BACKEND-INFRA-102": "SOCIAL_UNAVAILABLE",
  "BACKEND-INFRA-103": "SOCIAL_NOT_CONFIGURED",
};

/** 백엔드 코드든 프론트에서 정한 코드든 안내 코드로 바꾼다. 모르는 코드는 인증 실패로 본다 */
export function socialErrorOf(code: unknown): SocialLoginError {
  if (typeof code === "string" && Object.hasOwn(BACKEND_ERRORS, code)) return BACKEND_ERRORS[code];
  return isSocialLoginError(code) ? code : "SOCIAL_AUTH_FAILED";
}

/** 백엔드가 쓴 안내 문장(정지 사유 등). 그 문장을 만든 코드와 함께 남긴다 */
export const encodeNotice = (code: SocialLoginError, message: string) => JSON.stringify({ code, message });

/** 로그인 화면의 error 코드에 맞는 안내. 앞선 실패의 문장이 다른 코드의 안내를 덮지 않도록, 쿠키의 코드가 같을 때만 그 문장을 쓴다 */
export function noticeFor(error: unknown, rawNotice: string | undefined): string | undefined {
  if (!isSocialLoginError(error)) return undefined;
  try {
    const saved: unknown = rawNotice ? JSON.parse(rawNotice) : null;
    if (typeof saved === "object" && saved !== null) {
      const { code, message } = saved as Record<string, unknown>;
      if (code === error && typeof message === "string" && message) return message;
    }
  } catch {
    // 망가진 쿠키는 무시한다
  }
  return SOCIAL_LOGIN_MESSAGES[error];
}

/** 모르는 코드는 안내하지 않는다. 제공자를 알면 그 이름을 넣은 문장을 쓴다 */
export function socialLoginMessage(code: unknown, provider?: SocialProvider): string | undefined {
  if (!isSocialLoginError(code)) return undefined;
  const withName = provider && PROVIDER_MESSAGES[code];
  return withName ? withName(SOCIAL_LOGIN_PROVIDERS[provider].name) : SOCIAL_LOGIN_MESSAGES[code];
}

/** 제공자가 인가 코드를 들고 돌아오는 경로. 제공자 앱에 등록한 Redirect URI와 같아야 한다 */
export const socialCallbackPath = (provider: SocialProvider) => `/auth/${provider}/callback`;

export function socialRedirectUri(provider: SocialProvider, siteUrl: string) {
  return new URL(socialCallbackPath(provider), siteUrl).toString();
}

export function socialAuthorizeUrl(provider: SocialProvider, { clientId, redirectUri, state }: { clientId: string; redirectUri: string; state: string }) {
  const { authorizeUrl, params } = SOCIAL_LOGIN_PROVIDERS[provider];
  const url = new URL(authorizeUrl);
  for (const [key, value] of Object.entries(params)) url.searchParams.set(key, value);
  url.searchParams.set("client_id", clientId);
  url.searchParams.set("redirect_uri", redirectUri);
  url.searchParams.set("state", state);
  return url.toString();
}

/** 제공자로 보내기 전에 쿠키에 남기는 값 */
export type SocialLoginCookie = { state: string; next: string; linkEmail?: string };

export const encodeSocialLoginCookie = (value: SocialLoginCookie) => JSON.stringify(value);

export function decodeSocialLoginCookie(raw: string | undefined): SocialLoginCookie | null {
  if (!raw) return null;
  try {
    const value: unknown = JSON.parse(raw);
    if (typeof value !== "object" || value === null) return null;
    const { state, next, linkEmail } = value as Record<string, unknown>;
    if (typeof state !== "string" || state.length < 16) return null;
    if (linkEmail !== undefined && (typeof linkEmail !== "string" || !linkEmail)) return null;
    return { state, next: safeNextPath(next), ...(typeof linkEmail === "string" ? { linkEmail } : {}) };
  } catch {
    return null;
  }
}

export type SocialCallback = { ok: true; code: string; next: string } | { ok: false; error: SocialLoginError; next: string };

/** 제공자가 돌려보낸 주소를 확인한다. state가 쿠키와 같아야 우리가 시작한 로그인이다 */
export function readSocialCallback(params: URLSearchParams, rawCookie: string | undefined): SocialCallback {
  const saved = decodeSocialLoginCookie(rawCookie);
  const next = saved?.next ?? "/";
  const providerError = params.get("error");
  // 세 제공자 모두 동의를 취소하면 access_denied를 보낸다
  if (providerError) return { ok: false, error: providerError === "access_denied" ? "CANCELLED" : "SOCIAL_AUTH_FAILED", next };
  if (!saved || params.get("state") !== saved.state) return { ok: false, error: "STATE_MISMATCH", next };
  const code = params.get("code");
  if (!code) return { ok: false, error: "SOCIAL_AUTH_FAILED", next };
  return { ok: true, code, next };
}
