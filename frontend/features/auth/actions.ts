"use server";

import { redirect } from "next/navigation";
import { refresh } from "next/cache";
import { requireMember } from "@/features/session/guard";
import { ApiError, ApiNotConnectedError } from "@/lib/backend-http";
import { isEmailTaken, isNicknameTaken, login, loginAsDevAdmin, loginWithSocial, logout, signup, startSocialLink } from "./api";
import { landing } from "./landing";
import { SOCIAL_PROVIDERS, type AccountErrors, type LoginState, type SignupResult, type SocialProvider } from "./types";
import { hasErrors, validateAccount, validateProfile } from "./validation";

const text = (form: FormData, name: string) => {
  const value = form.get(name);
  return typeof value === "string" ? value : "";
};

/** 폼 안에 보여 줄 문구. 예상하지 못한 오류는 그대로 던진다 */
function messageOf(error: unknown) {
  if (error instanceof ApiNotConnectedError) return "아직 연동되지 않은 API예요.";
  if (error instanceof ApiError) return error.message;
  throw error;
}

export async function loginAction(_: LoginState, form: FormData): Promise<LoginState> {
  const email = text(form, "email").trim();
  const password = text(form, "password");
  const remember = form.get("remember") === "on";
  const fail = (error: string): LoginState => ({ error, email, remember });

  if (!email || !password) return fail("이메일과 비밀번호를 입력해 주세요.");
  try {
    if (!(await login({ email, password, remember }))) return fail("이메일이나 비밀번호가 맞지 않아요.");
  } catch (error) {
    return fail(messageOf(error));
  }
  redirect(await landing(form.get("next")));
}

/** 운영 배포 전 삭제 (#69) */
export async function devAdminLoginAction(): Promise<LoginState> {
  try {
    await loginAsDevAdmin();
  } catch (error) {
    return { error: messageOf(error) };
  }
  redirect("/admin");
}

export async function socialLoginAction(_: LoginState, form: FormData): Promise<LoginState> {
  const provider = text(form, "provider") as SocialProvider;
  if (!SOCIAL_PROVIDERS.includes(provider)) return { error: "지원하지 않는 로그인 방식이에요." };
  let redirectTo: string | undefined;
  try {
    redirectTo = await loginWithSocial(provider, form.get("next"));
  } catch (error) {
    return { error: messageOf(error) };
  }
  // 실제 소셜 로그인은 제공자의 동의 화면으로 보낸다. 돌아오면 /auth/{provider}/callback이 로그인을 마친다
  redirect(redirectTo ?? (await landing(form.get("next"))));
}

const readAccount = (form: FormData) => ({
  email: text(form, "email").trim(),
  password: text(form, "password"),
  passwordConfirm: text(form, "passwordConfirm"),
  consents: {
    termsOfService: form.get("termsOfService") === "true",
    privacyCollection: form.get("privacyCollection") === "true",
    interviewRecording: form.get("interviewRecording") === "true",
  },
});

async function checkAccount(account: ReturnType<typeof readAccount>): Promise<AccountErrors> {
  const errors = validateAccount({ ...account, agreed: Object.values(account.consents).every(Boolean) });
  if (!errors.email && (await isEmailTaken(account.email))) errors.email = "이미 가입한 이메일이에요.";
  return errors;
}

/** 1단계에서 다음으로 넘어가도 되는지 확인한다 */
export async function checkAccountAction(form: FormData): Promise<SignupResult> {
  try {
    const account = await checkAccount(readAccount(form));
    return hasErrors(account) ? { ok: false, account } : { ok: true };
  } catch (error) {
    return { ok: false, error: messageOf(error) };
  }
}

/** 화면의 검사를 믿지 않고 두 단계를 모두 다시 확인한다 */
export async function signupAction(form: FormData): Promise<SignupResult> {
  const input = readAccount(form);
  const nickname = text(form, "nickname").trim();
  const file = form.get("photo");
  const photo = file instanceof File && file.size > 0 ? file : null;
  try {
    const account = await checkAccount(input);
    if (hasErrors(account)) return { ok: false, account };
    const profile = validateProfile({ nickname, photo });
    if (hasErrors(profile)) return { ok: false, profile };
    if (await isNicknameTaken(nickname)) return { ok: false, profile: { nickname: "이미 사용 중인 닉네임이에요." } };
    const signedIn = await signup({ email: input.email, password: input.password, nickname, photo, consents: input.consents });
    return { ok: true, signedIn };
  } catch (error) {
    if (error instanceof ApiError) {
      const { email, password, nickname, photo, termsOfService, privacyCollection, interviewRecording } = error.validationErrors ?? {};
      const agreements = termsOfService ?? privacyCollection ?? interviewRecording;
      const account = email || password || agreements ? { email, password, agreements } : undefined;
      const profile = nickname || photo ? { nickname, photo } : undefined;
      if (account || profile) return { ok: false, account, profile };
      if (error.code === "BACKEND-BUSINESS-104") return { ok: false, account: { email: error.message } };
      if (error.code === "BACKEND-BUSINESS-105") return { ok: false, profile: { nickname: error.message } };
      if (error.code === "BACKEND-BUSINESS-106") return { ok: false, account: { agreements: error.message } };
    }
    return { ok: false, error: messageOf(error) };
  }
}

export async function logoutAction() {
  await logout();
  redirect("/");
}


export async function socialLinkAction(provider: SocialProvider): Promise<{ ok: boolean; message?: string }> {
  if (!SOCIAL_PROVIDERS.includes(provider)) return { ok: false, message: "지원하지 않는 로그인 방식이에요." };
  await requireMember("/my/settings");
  let destination: string | void;
  try {
    destination = await startSocialLink(provider);
  } catch (error) {
    return { ok: false, message: messageOf(error) };
  }
  if (destination) redirect(destination);
  refresh();
  return { ok: true };
}
