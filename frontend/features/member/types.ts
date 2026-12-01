/** 프로필 형식은 docs/backend/user/profile.md */
export type LinkedLogin = { provider: "kakao" | "google" | "github"; label: string; /** 연결된 계정 이름. 연결하지 않았으면 null */ account: string | null };
/** hasPassword가 false면 소셜 로그인으로만 가입한 회원이다 */
export type Profile = { nickname: string; email: string; hasPassword: boolean; links: LinkedLogin[] };
export type SaveResult<E = { error?: string }> = { ok: boolean; message?: string; errors?: E };
