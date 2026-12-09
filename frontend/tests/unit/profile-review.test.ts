import { beforeEach, expect, it, vi } from "vitest";
import { ApiError, ApiNotConnectedError } from "@/lib/backend-http";
import { getSidebarProfile } from "@/features/member/api";
import { updateProfileAction } from "@/features/member/actions";

const mocks = vi.hoisted(() => ({ backend: vi.fn(), mode: vi.fn(), nickname: vi.fn(), refresh: vi.fn() }));
vi.mock("server-only", () => ({}));
vi.mock("next/cache", () => ({ refresh: mocks.refresh }));
vi.mock("@/features/session/guard", () => ({ requireMember: vi.fn() }));
vi.mock("@/features/session/session", () => ({ getAccessToken: async () => "token", endSession: vi.fn() }));
vi.mock("@/demo/mode", () => ({ getDataMode: mocks.mode }));
vi.mock("@/demo/member", () => ({ updateDemoNickname: mocks.nickname }));
vi.mock("@/lib/backend-http", async original => ({ ...await original<typeof import("@/lib/backend-http")>(), callBackend: mocks.backend }));
beforeEach(() => { vi.resetAllMocks(); mocks.mode.mockResolvedValue("api"); });
const session = { nickname: "회원이름", email: "member@example.test" };

it("프로필 API 장애 시 사이드바는 세션 값과 기본 사진으로 표시한다", async () => {
  for (const error of [new ApiNotConnectedError("/profile"), new ApiError(503, undefined, "unavailable")]) {
    mocks.backend.mockRejectedValueOnce(error);
    expect(await getSidebarProfile(session)).toEqual({ ...session, photoVersion: null });
  }
});
it("프로필 인증 거절은 기본 이미지로 조용히 대체하지 않는다", async () => {
  const error = new ApiError(401, undefined, "로그인이 필요해요");
  mocks.backend.mockRejectedValueOnce(error);
  await expect(getSidebarProfile(session)).rejects.toBe(error);
});
it("목업 저장은 사진 미리보기를 유지하고 실제 저장만 선택을 초기화한다", async () => {
  const form = new FormData();
  form.set("nickname", session.nickname);
  mocks.mode.mockResolvedValue("mock");
  expect(await updateProfileAction(form)).toMatchObject({ ok: true, preservePhotoPreview: true });
  expect(mocks.nickname).toHaveBeenCalledWith(session.nickname);
  mocks.mode.mockResolvedValue("api");
  expect(await updateProfileAction(form)).toMatchObject({ ok: true, preservePhotoPreview: false });
  expect(mocks.refresh).toHaveBeenCalledTimes(2);
});
