import type { Metadata } from "next";
import { Suspense } from "react";
import { SiteFrame } from "@/app/_components/SiteFrame/SiteFrame";
import { TopBar } from "@/app/_components/TopBar/TopBar";
import { PATHS } from "@/app/_lib/paths";
import { getDocumentGroups } from "@/features/interview/api";
import { getUsage } from "@/features/member/api";
import { initialSetup, todayInSeoul } from "@/features/interview/setup";
import { requireMember } from "@/features/session/guard";
import { InterviewSetup } from "./_components/InterviewSetup/InterviewSetup";

export const metadata: Metadata = { title: "모의 면접 준비" };

type Props = { searchParams: Promise<Record<string, string | string[] | undefined>> };

/** 면접실 레이아웃 그룹에 있지만, 준비 화면은 사이트 푸터까지 그린다 */
export default function NewInterviewPage({ searchParams }: Props) {
  return (
    <SiteFrame>
      <TopBar current={PATHS.newInterview} />
      <Suspense>
        <Setup searchParams={searchParams} />
      </Suspense>
    </SiteFrame>
  );
}

async function Setup({ searchParams }: Props) {
  await requireMember(PATHS.newInterview);
  const [groups, usage, params] = await Promise.all([getDocumentGroups(), getUsage(), searchParams]);
  const today = todayInSeoul(new Date());
  const initial = initialSetup(groups, params, today);
  // 주소가 바뀔 때만 처음부터 다시 그린다. 서류 그룹을 새로 만들어 목록만 바뀌면 고른 값을 그대로 둔다
  return <InterviewSetup key={JSON.stringify(params)} initial={initial} groups={groups} today={today} usage={usage} />;
}
