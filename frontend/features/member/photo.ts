export const DEFAULT_PROFILE_IMAGE = "/brand/logo-light.png";

/** 사진을 교체하면 URL도 바꿔 브라우저에 남아 있는 이전 사진을 갱신한다. */
export const profilePhotoUrl = (version?: string | null) => version
  ? `/api/members/me/profile/photo?v=${encodeURIComponent(version)}`
  : DEFAULT_PROFILE_IMAGE;
