import { describe, expect, it } from "vitest";
import {
  decodeSocialLoginCookie,
  encodeNotice,
  encodeSocialLoginCookie,
  isSocialProvider,
  noticeFor,
  readSocialCallback,
  socialAuthorizeUrl,
  socialErrorOf,
  socialLoginMessage,
  socialRedirectUri,
} from "@/features/auth/social";

const STATE = "0b7c1d3e-5f6a-4b8c-9d0e-1f2a3b4c5d6e";
const cookie = encodeSocialLoginCookie({ state: STATE, next: "/interviews/new" });
const params = (query: string) => new URLSearchParams(query);
const authorize = (provider: "kakao" | "google" | "github") => {
  const url = new URL(socialAuthorizeUrl(provider, { clientId: "client-id", redirectUri: socialRedirectUri(provider, "http://localhost:3000"), state: STATE }));
  return { address: url.origin + url.pathname, query: Object.fromEntries(url.searchParams) };
};

describe("동의 화면 주소", () => {
  it("Redirect URI는 사이트 주소 뒤에 제공자별 콜백 경로를 붙인다", () => {
    expect(socialRedirectUri("kakao", "http://localhost:3000")).toBe("http://localhost:3000/auth/kakao/callback");
    expect(socialRedirectUri("google", "http://answerfit.newlecture.com/")).toBe("http://answerfit.newlecture.com/auth/google/callback");
    expect(socialRedirectUri("github", "http://localhost:3000")).toBe("http://localhost:3000/auth/github/callback");
  });

  it("카카오: 코드 방식, 키, Redirect URI, state", () => {
    expect(authorize("kakao")).toEqual({
      address: "https://kauth.kakao.com/oauth/authorize",
      query: { response_type: "code", client_id: "client-id", redirect_uri: "http://localhost:3000/auth/kakao/callback", state: STATE },
    });
  });

  it("구글: 이메일과 프로필 권한을 함께 요청한다", () => {
    expect(authorize("google")).toEqual({
      address: "https://accounts.google.com/o/oauth2/v2/auth",
      query: { response_type: "code", scope: "openid email profile", client_id: "client-id", redirect_uri: "http://localhost:3000/auth/google/callback", state: STATE },
    });
  });

  it("GitHub: 비공개 이메일을 읽을 user:email 권한을 요청한다", () => {
    expect(authorize("github")).toEqual({
      address: "https://github.com/login/oauth/authorize",
      query: { scope: "read:user user:email", client_id: "client-id", redirect_uri: "http://localhost:3000/auth/github/callback", state: STATE },
    });
  });

  it("아는 제공자만 받는다", () => {
    expect(["kakao", "google", "github"].every(isSocialProvider)).toBe(true);
    expect(isSocialProvider("naver")).toBe(false);
    expect(isSocialProvider("toString")).toBe(false);
    expect(isSocialProvider(undefined)).toBe(false);
  });
});

describe("콜백 확인", () => {
  it("state가 쿠키와 같으면 인가 코드와 돌아갈 주소를 준다", () => {
    expect(readSocialCallback(params(`code=abc&state=${STATE}`), cookie)).toEqual({ ok: true, code: "abc", next: "/interviews/new" });
  });

  it.each([
    ["state가 다르다", `code=abc&state=other-state-value-123`, cookie],
    ["state가 없다", "code=abc", cookie],
    ["쿠키가 없다(10분 지남, 다른 브라우저)", `code=abc&state=${STATE}`, undefined],
    ["쿠키가 망가졌다", `code=abc&state=${STATE}`, "{not json"],
  ])("%s → STATE_MISMATCH", (_, query, raw) => {
    expect(readSocialCallback(params(query), raw)).toMatchObject({ ok: false, error: "STATE_MISMATCH" });
  });

  it("동의를 취소하면 CANCELLED, 다른 제공자 오류는 SOCIAL_AUTH_FAILED", () => {
    expect(readSocialCallback(params(`error=access_denied&state=${STATE}`), cookie)).toEqual({ ok: false, error: "CANCELLED", next: "/interviews/new" });
    expect(readSocialCallback(params(`error=server_error&state=${STATE}`), cookie)).toMatchObject({ ok: false, error: "SOCIAL_AUTH_FAILED" });
    expect(readSocialCallback(params(`error=redirect_uri_mismatch&state=${STATE}`), cookie)).toMatchObject({ ok: false, error: "SOCIAL_AUTH_FAILED" });
  });

  it("코드가 없으면 SOCIAL_AUTH_FAILED", () => {
    expect(readSocialCallback(params(`state=${STATE}`), cookie)).toMatchObject({ ok: false, error: "SOCIAL_AUTH_FAILED" });
  });

  it("쿠키의 돌아갈 주소도 사이트 안의 경로만 받는다", () => {
    expect(decodeSocialLoginCookie(encodeSocialLoginCookie({ state: STATE, next: "//evil.example" }))).toEqual({ state: STATE, next: "/" });
  });

  it("짧거나 문자열이 아닌 state는 쿠키를 버린다", () => {
    expect(decodeSocialLoginCookie(JSON.stringify({ state: "short", next: "/" }))).toBeNull();
    expect(decodeSocialLoginCookie(JSON.stringify({ state: 123, next: "/" }))).toBeNull();
    expect(decodeSocialLoginCookie("null")).toBeNull();
  });
});

describe("로그인 화면 안내", () => {
  const suspended = encodeNotice("SUSPENDED", "이용이 정지된 계정이에요. 사유: 같은 질문을 반복해서 등록함");

  it("쿠키에 남긴 문장은 같은 코드일 때만 쓴다", () => {
    expect(noticeFor("SUSPENDED", suspended)).toBe("이용이 정지된 계정이에요. 사유: 같은 질문을 반복해서 등록함");
    expect(noticeFor("CANCELLED", suspended)).toBe("로그인을 취소했어요.");
    expect(noticeFor("CANCELLED", encodeNotice("CANCELLED", "GitHub 로그인을 취소했어요."))).toBe("GitHub 로그인을 취소했어요.");
  });

  it("쿠키가 없거나 망가졌으면 정해진 문장, 모르는 코드는 안내 없음", () => {
    expect(noticeFor("SUSPENDED", undefined)).toBe("이용이 정지된 계정이에요.");
    expect(noticeFor("SUSPENDED", "{broken")).toBe("이용이 정지된 계정이에요.");
    expect(noticeFor("toString", suspended)).toBeUndefined();
  });

  it("제공자를 알면 그 이름을 넣고, 모르면 공통 문장을 쓴다", () => {
    expect(socialLoginMessage("CANCELLED", "kakao")).toBe("카카오 로그인을 취소했어요.");
    expect(socialLoginMessage("SOCIAL_UNAVAILABLE", "google")).toBe("구글 서버와 연결하지 못했어요. 잠시 뒤 다시 시도해 주세요.");
    expect(socialLoginMessage("SOCIAL_NOT_CONFIGURED", "github")).toBe("GitHub 로그인이 아직 설정되지 않았어요.");
    expect(socialLoginMessage("EMAIL_NOT_VERIFIED", "github")).toBe("GitHub 계정의 이메일 인증을 마친 뒤 다시 시도해 주세요.");
    expect(socialLoginMessage("STATE_MISMATCH", "google")).toBe("로그인 요청이 만료됐어요. 다시 시도해 주세요.");
    expect(socialLoginMessage("SOCIAL_AUTH_FAILED")).toBe("소셜 로그인 인증에 실패했어요. 다시 시도해 주세요.");
  });

  it("아는 코드만 문장으로 바꾼다", () => {
    expect(socialLoginMessage("EMAIL_ALREADY_REGISTERED")).toBe("이메일로 가입한 계정이에요. 이메일로 로그인해 주세요.");
    expect(socialLoginMessage("toString")).toBeUndefined();
    expect(socialLoginMessage("<script>")).toBeUndefined();
    expect(socialLoginMessage(["SUSPENDED"])).toBeUndefined();
  });
});

describe("백엔드 오류 코드 → 안내 코드", () => {
  it.each([
    ["BACKEND-BUSINESS-108", "EMAIL_NOT_VERIFIED"],
    ["BACKEND-BUSINESS-109", "EMAIL_ALREADY_REGISTERED"],
    ["BACKEND-BUSINESS-110", "SUSPENDED"],
    ["BACKEND-BUSINESS-111", "WITHDRAWN"],
    ["BACKEND-INFRA-101", "SOCIAL_AUTH_FAILED"],
    ["BACKEND-INFRA-102", "SOCIAL_UNAVAILABLE"],
    ["BACKEND-INFRA-103", "SOCIAL_NOT_CONFIGURED"],
    ["SOCIAL_NOT_CONFIGURED", "SOCIAL_NOT_CONFIGURED"],
    ["BACKEND-GLOBAL-102", "SOCIAL_AUTH_FAILED"],
    [undefined, "SOCIAL_AUTH_FAILED"],
    ["toString", "SOCIAL_AUTH_FAILED"],
  ])("%s → %s", (code, expected) => {
    expect(socialErrorOf(code)).toBe(expected);
  });
});


it("소셜 연결은 시작한 회원을 state 쿠키에 묶고 잘못된 식별자는 거절한다", () => {
  const saved = { state: STATE, next: "/my/settings", linkEmail: "local@example.test" };
  expect(decodeSocialLoginCookie(encodeSocialLoginCookie(saved))).toEqual(saved);
  expect(decodeSocialLoginCookie(JSON.stringify({ ...saved, linkEmail: 123 }))).toBeNull();
});
