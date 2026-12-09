import { describe, expect, it, vi } from "vitest";

vi.mock("server-only", () => ({}));
vi.mock("@/features/auth/landing", () => ({}));
vi.mock("@/features/auth/api", () => ({
  isEmailTaken: vi.fn().mockResolvedValue(false),
  isNicknameTaken: vi.fn().mockResolvedValue(false),
  signup: vi.fn(),
}));

import { signupAction } from "@/features/auth/actions";
import { signup } from "@/features/auth/api";
import { ApiError } from "@/lib/backend-http";

describe("signupAction 서버 검증 오류", () => {
  const form = new FormData();
  form.set("email", "jiwoo@answerfit.kr");
  form.set("password", "answerfit1");
  form.set("passwordConfirm", "answerfit1");
  form.set("nickname", "지우");
  form.set("termsOfService", "true");
  form.set("privacyCollection", "true");
  form.set("interviewRecording", "true");

  it("계정과 프로필 오류를 각 단계의 입력란에 전달한다", async () => {
    vi.mocked(signup).mockRejectedValueOnce(new ApiError(400, undefined, "입력 오류", {
      password: "비밀번호 오류",
      privacyCollection: "동의 오류",
      nickname: "닉네임 오류",
      photo: "사진 오류",
    }));

    expect(await signupAction(form)).toMatchObject({
      ok: false,
      account: { password: "비밀번호 오류", agreements: "동의 오류" },
      profile: { nickname: "닉네임 오류", photo: "사진 오류" },
    });
  });

  it("알 수 없는 필드의 오류는 공통 메시지로 전달한다", async () => {
    vi.mocked(signup).mockRejectedValueOnce(new ApiError(400, undefined, "입력 오류", { unknown: "알 수 없는 필드" }));

    expect(await signupAction(form)).toEqual({ ok: false, error: "입력 오류" });
  });
});
