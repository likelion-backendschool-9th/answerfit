export const DEFAULT_PROFILE_IMAGE = "/brand/logo-light.png";

/** 사진을 교체하면 URL도 바꿔 브라우저에 남아 있는 이전 사진을 갱신한다. */
export const profilePhotoUrl = (version?: string | null) => version
  ? `/api/members/me/profile/photo?v=${encodeURIComponent(version)}`
  : DEFAULT_PROFILE_IMAGE;

/** 실패한 URL만 기본 이미지로 바꾸고 새 버전은 다시 불러온다. */
export const profilePhotoSource = (src?: string | null, failed?: string | null) => {
  const wanted = src ?? DEFAULT_PROFILE_IMAGE;
  return wanted === failed ? DEFAULT_PROFILE_IMAGE : wanted;
};
