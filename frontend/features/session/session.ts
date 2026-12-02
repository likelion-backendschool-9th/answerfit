import "server-only";
import { cookies } from "next/headers";
import { redirect, unstable_rethrow } from "next/navigation";
import { getDataMode, isSwitchable } from "@/demo/mode";
import { clearDemoSession, readDemoSession, writeDemoSession } from "@/demo/session";
import { ApiError, callBackend } from "@/lib/backend-http";
import type { Session } from "./types";

const TOKEN_COOKIE = "access-token";
/** 이용 정지(docs/api-response.md). 정지된 회원은 로그아웃시키고 로그인 화면에 사유를 보인다 */
const SUSPENDED = "BACKEND-BUSINESS-110";
export const SUSPENDED_LOGOUT_PATH = "/auth/suspended";
/** "로그인 상태 유지"를 고르면 14일. 고르지 않으면 브라우저를 닫을 때까지 */
const REMEMBER_SECONDS = 60 * 60 * 24 * 14;

export async function getAccessToken() {
  return (await cookies()).get(TOKEN_COOKIE)?.value;
}

export async function getSession(): Promise<Session | null> {
  if ((await getDataMode()) === "mock") return readDemoSession();
  const token = await getAccessToken();
  if (!token) return null;
  try {
    return await callBackend<Session>("/api/v1/members/me", { token });
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return null;
    // 화면을 그리는 중에는 쿠키를 지울 수 없어, 쿠키를 지우는 라우트로 보낸다
    if (error instanceof ApiError && error.code === SUSPENDED) redirect(SUSPENDED_LOGOUT_PATH);
    throw error;
  }
}

/**
 * 머리글·알림처럼 화면 일부가 쓴다. 백엔드에 닿지 않으면 비회원처럼 그리지만,
 * 정지 회원을 로그아웃 라우트로 보내는 redirect는 삼키지 않는다
 */
export async function getSessionOrNull(): Promise<Session | null> {
  try {
    return await getSession();
  } catch (error) {
    unstable_rethrow(error);
    return null;
  }
}

/** 목업은 회원 정보를, 실제 API는 토큰을 받는다 */
export async function startSession(credential: { demo: Session } | { accessToken: string }, remember: boolean) {
  const maxAge = remember ? REMEMBER_SECONDS : undefined;
  if ("demo" in credential) return writeDemoSession(credential.demo, maxAge);
  (await cookies()).set(TOKEN_COOKIE, credential.accessToken, {
    path: "/",
    httpOnly: true,
    sameSite: "lax",
    // http로 여는 로컬·테스트 서버만 예외다. 환경을 모르면 운영으로 본다
    secure: !isSwitchable(),
    maxAge,
  });
}

export async function endSession() {
  await clearDemoSession();
  (await cookies()).delete(TOKEN_COOKIE);
}
