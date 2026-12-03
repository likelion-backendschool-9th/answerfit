/** 프로필 형식은 docs/backend/user/profile.md */
export type LinkedLogin = { provider: "kakao" | "google" | "github"; label: string; /** 연결된 계정 이름. 연결하지 않았으면 null */ account: string | null };
/** hasPassword가 false면 소셜 로그인으로만 가입한 회원이다 */
export type Profile = { nickname: string; email: string; hasPassword: boolean; links: LinkedLogin[]; photoVersion: string | null };
export type SaveResult<E = { error?: string }> = { ok: boolean; message?: string; errors?: E };
/** 계정당 면접 이용 현황. 한도와 남은 횟수가 null이면 무제한이다. docs/backend/user/interview-limit.md */
export type Usage = { interviewLimit: number | null; used: number; remaining: number | null };
