"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { PATHS } from "@/app/_lib/paths";
import { addressId, unconfirmed } from "@/features/experience/saver";
import type { Experience } from "@/features/experience/types";
import { ExperienceForm } from "../ExperienceForm/ExperienceForm";

type Props = { id: string; /** 아직 저장하지 않은 새 경험이면 null */ experience: Experience | null; custom: string[] };

/** 모바일 상세 화면의 폼. 표의 행 메뉴가 없는 화면이라 경험 삭제도 여기서 한다 */
export function ExperienceDetail({ id, experience, custom }: Props) {
  const router = useRouter();
  /** 이미 저장한 임시 주소로 새로 들어왔으면(뒤로 가기 등) 실제 주소로 보낸다. 빈 폼이 저장된 경험을 덮어쓰지 않게 한다 */
  const [moved] = useState(() => (addressId(id) === id ? null : addressId(id)));
  useEffect(() => {
    if (moved) router.replace(PATHS.experience(moved));
  }, [moved, router]);
  const [initial] = useState(() => experience ?? unconfirmed(id));
  if (moved) return null;
  return <ExperienceForm draftId={id} experience={initial} custom={custom} heading="h1" onRemoved={() => router.replace(PATHS.experiences)} />;
}
