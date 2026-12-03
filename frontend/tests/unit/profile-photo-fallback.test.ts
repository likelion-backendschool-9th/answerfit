import { expect, it } from "vitest";
import { DEFAULT_PROFILE_IMAGE, profilePhotoSource } from "@/features/member/photo";

it("실패한 사진은 기본 이미지로 바꾸고 새 버전은 다시 시도한다", () => {
  const first = "/api/members/me/profile/photo?v=first";
  const second = "/api/members/me/profile/photo?v=second";
  expect(profilePhotoSource(first, null)).toBe(first);
  expect(profilePhotoSource(first, first)).toBe(DEFAULT_PROFILE_IMAGE);
  expect(profilePhotoSource(second, first)).toBe(second);
  expect(profilePhotoSource(null)).toBe(DEFAULT_PROFILE_IMAGE);
});
