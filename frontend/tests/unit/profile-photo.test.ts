import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { expect, it } from "vitest";
import { ProfilePhoto } from "@/features/member/components/ProfilePhoto/ProfilePhoto";
import { DEFAULT_PROFILE_IMAGE, profilePhotoUrl } from "@/features/member/photo";

it("사진이 없으면 기존 기본 이미지를 사용한다", () => {
  expect(profilePhotoUrl(null)).toBe(DEFAULT_PROFILE_IMAGE);
  expect(profilePhotoUrl()).toBe(DEFAULT_PROFILE_IMAGE);
});
it("저장된 버전으로 사진을 표시하고 교체 후 URL이 달라진다", () => {
  expect(profilePhotoUrl("first")).toBe("/api/members/me/profile/photo?v=first");
  expect(profilePhotoUrl("second")).not.toBe(profilePhotoUrl("first"));
  expect(profilePhotoUrl("key&other=1")).toContain("v=key%26other%3D1");
});
it("인증이 필요한 사진은 이미지 최적화 프록시 없이 직접 표시한다", () => {
  const html = renderToStaticMarkup(createElement(ProfilePhoto, { src: profilePhotoUrl("saved"), alt: "프로필 사진", size: 48 }));
  expect(html).toContain('src="/api/members/me/profile/photo?v=saved"');
  expect(html).not.toContain("/_next/image");
});
