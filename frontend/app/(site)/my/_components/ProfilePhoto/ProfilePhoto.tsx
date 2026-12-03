"use client";

import Image from "next/image";
import { useState } from "react";
import { DEFAULT_PROFILE_IMAGE, profilePhotoSource } from "@/features/member/photo";

type Props = { src?: string | null; alt: string; size: number; className?: string };

/** 인증 쿠키가 필요한 사진은 Next 이미지 최적화 프록시를 거치지 않는다. */
export function ProfilePhoto({ src, alt, size, className }: Props) {
  const [failed, setFailed] = useState<string | null>(null);
  const wanted = src ?? DEFAULT_PROFILE_IMAGE;
  return <Image src={profilePhotoSource(src, failed)} alt={alt} width={size} height={size}
    className={className} unoptimized onError={() => setFailed(wanted)} />;
}
