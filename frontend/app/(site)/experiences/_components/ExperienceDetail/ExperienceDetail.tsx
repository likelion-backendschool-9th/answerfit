"use client";

import { useRouter } from "next/navigation";
import { PATHS } from "@/app/_lib/paths";
import type { Experience } from "@/features/experience/types";
import { ExperienceForm } from "../ExperienceForm/ExperienceForm";

type Props = { id: string; /** 아직 저장하지 않은 새 경험이면 null */ experience: Experience | null; custom: string[] };

/** 모바일 상세 화면의 폼. 표의 행 메뉴가 없는 화면이라 경험 삭제도 여기서 한다 */
export function ExperienceDetail({ id, experience, custom }: Props) {
  const router = useRouter();
  return <ExperienceForm newId={id} experience={experience} custom={custom} heading="h1" onRemoved={() => router.replace(PATHS.experiences)} />;
}
