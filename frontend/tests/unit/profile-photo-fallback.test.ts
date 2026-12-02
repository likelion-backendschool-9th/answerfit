import { beforeEach, expect, it, vi } from "vitest";
import { ProfilePhoto } from "@/app/(site)/my/_components/ProfilePhoto/ProfilePhoto";
import { DEFAULT_PROFILE_IMAGE } from "@/features/member/photo";
const state = vi.hoisted(() => ({ failed: null as string | null }));
vi.mock("react", async original => ({
  ...await original<typeof import("react")>(),
  useState: () => [state.failed, (value: string) => { state.failed = value; }],
}));
beforeEach(() => { state.failed = null; });
it("사진 로딩 실패 시 기본 이미지를 표시하고 새 버전은 다시 시도한다", () => {
  const props = { src: "/api/members/me/profile/photo?v=first", alt: "프로필 사진", size: 48 };
  const initial = ProfilePhoto(props);
  initial.props.onError();
  expect(ProfilePhoto(props).props.src).toBe(DEFAULT_PROFILE_IMAGE);
  expect(ProfilePhoto({ ...props, src: "/api/members/me/profile/photo?v=second" }).props.src).toContain("v=second");
});
