import "server-only";
import { cache } from "react";
import { redirect } from "next/navigation";
import { clearDemoRecords, demoLearning, demoProfile, isDemoPassword, setDemoLink, updateDemoNickname } from "@/demo/member";
import { getDataMode } from "@/demo/mode";
import { requireMember } from "@/features/session/guard";
import { endSession, getAccessToken } from "@/features/session/session";
import { ApiError, ApiNotConnectedError, callBackend } from "@/lib/backend-http";
import type { Learning } from "./learning";
import type { LinkedLogin, Profile, Usage } from "./types";

const call = async <T>(path: string, method = "GET", body?: object | FormData) => callBackend<T>(path, { method, body, token: await getAccessToken() });
const inMock = async () => (await getDataMode()) === "mock";

export const getProfile = cache(async (): Promise<Profile> => {
  await requireMember();
  const profile = (await inMock()) ? await demoProfile() : await call<Profile>("/api/v1/members/me/profile");
  if (!profile) redirect("/login");
  return profile;
});

/** 목업은 기본 한도(3회)에 오늘 본 면접이 없는 것으로 보인다 */
export async function getUsage(): Promise<Usage> {
  await requireMember();
  if (await inMock()) return { dailyLimit: 3, usedToday: 0, remainingToday: 3 };
  return call<Usage>("/api/v1/members/me/usage");
}

export async function getLearning(): Promise<Learning> {
  await requireMember();
  return (await inMock()) ? demoLearning() : call("/api/v1/members/me/learning");
}

/** 목업은 사진을 저장하지 않는다. photo가 null이면 사진을 그대로 두고, "default"면 기본 이미지로 바꾼다 */
export async function updateProfile(nickname: string, photo: File | "default" | null) {
  await requireMember();
  if (await inMock()) {
    await updateDemoNickname(nickname);
    return { preservePhotoPreview: true };
  }
  const form = new FormData();
  form.set("nickname", nickname);
  if (photo === "default") form.set("useDefaultPhoto", "true");
  else if (photo) form.set("photo", photo);
  await call("/api/v1/members/me/profile", "PUT", form);
  return { preservePhotoPreview: false };
}

/** 현재 비밀번호가 맞지 않음(PASSWORD_MISMATCH) */
const PASSWORD_MISMATCH = "BACKEND-BUSINESS-112";

/** 현재 비밀번호가 틀리면 false */
export async function changePassword(current: string, next: string): Promise<boolean> {
  await requireMember();
  if (await inMock()) return isDemoPassword(current);
  try {
    await call("/api/v1/members/me/password", "PUT", { current, next });
    return true;
  } catch (error) {
    if (error instanceof ApiError && error.code === PASSWORD_MISMATCH) return false;
    throw error;
  }
}

export async function setLink(provider: LinkedLogin["provider"], linked: boolean) {
  await requireMember();
  if (await inMock()) return setDemoLink(provider, linked);
  if (linked) throw new ApiError(400, undefined, "소셜 계정 인증을 먼저 진행해 주세요.");
  await call(`/api/v1/members/me/links/${provider}`, "DELETE");
}

export async function withdraw() {
  await requireMember();
  if (await inMock()) await clearDemoRecords();
  else await call("/api/v1/members/me", "DELETE");
  await endSession();
}

/** 사이드바 부가 조회 실패가 본문까지 막지 않게 한다. 인증 거절은 그대로 전달한다. */
export async function getSidebarProfile(session: Pick<Profile, "nickname" | "email">) {
  try {
    return await getProfile();
  } catch (error) {
    if (error instanceof ApiNotConnectedError || (error instanceof ApiError && error.status >= 500)) {
      return { ...session, photoVersion: null };
    }
    throw error;
  }
}
