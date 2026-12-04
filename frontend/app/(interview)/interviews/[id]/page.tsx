import type { Metadata } from "next";
import { Suspense } from "react";
import { notFound } from "next/navigation";
import { Main } from "@/app/_components/Main/Main";
import { getInterview, getPtState } from "@/features/interview/api";
import { requireMember } from "@/features/session/guard";
import { InterviewRoom } from "./_components/InterviewRoom/InterviewRoom";
import { PtRoom } from "./_components/PtRoom/PtRoom";

export const metadata: Metadata = { title: "면접 진행" };

type Props = { params: Promise<{ id: string }> };

/** 푸터가 없는 화면이라 본문을 직접 그린다 */
export default function InterviewPage({ params }: Props) {
  return (
    <Main>
      <Suspense>
        <Room params={params} />
      </Suspense>
    </Main>
  );
}

async function Room({ params }: Props) {
  const { id } = await params;
  await requireMember(`/interviews/${id}`);
  const interview = await getInterview(id);
  if (!interview) notFound();
  if (interview.type !== "pt") return <InterviewRoom key={interview.id} interview={interview} />;
  const pt = await getPtState(id);
  if (!pt) notFound();
  if (pt.phase !== "qna") return <PtRoom key={interview.id} interview={interview} initial={pt} />;
  // 첫 문항은 이미 마친 발표다. 질의응답부터 기존 면접실이 묻는다
  return <InterviewRoom key={interview.id} interview={{ ...interview, questions: interview.questions.slice(1) }} />;
}
