import type { Metadata } from "next";
import { socialLinkNotice } from "@/features/auth/api";
import { PATHS } from "@/app/_lib/paths";
import { getProfile } from "@/features/member/api";
import { requireMember } from "@/features/session/guard";
import { PageHeading } from "../_components/PageHeading/PageHeading";
import { LinkedLogins } from "./_components/LinkedLogins/LinkedLogins";
import { PasswordForm } from "./_components/PasswordForm/PasswordForm";
import { ProfileForm } from "./_components/ProfileForm/ProfileForm";
import { SettingsCard } from "./_components/SettingsCard/SettingsCard";
import { Withdraw } from "./_components/Withdraw/Withdraw";

export const metadata: Metadata = { title: "계정 설정" };

export default async function SettingsPage({ searchParams }: { searchParams: Promise<{ linkError?: string | string[] }> }) {
  await requireMember(PATHS.mySettings);
  const linkError = await socialLinkNotice((await searchParams).linkError);
  const { nickname, email, hasPassword, links, photoVersion } = await getProfile();
  return (
    <>
      <PageHeading title="계정 설정" />
      <ProfileForm key={email} nickname={nickname} email={email} photoVersion={photoVersion} />
      {hasPassword ? (
        <PasswordForm />
      ) : (
        <SettingsCard title="비밀번호 변경" description="소셜 계정으로 가입해 비밀번호가 없어요. 가입한 소셜 계정으로 로그인해 주세요." />
      )}
      <LinkedLogins key={linkError} links={links} initialError={linkError} />
      <Withdraw />
    </>
  );
}
