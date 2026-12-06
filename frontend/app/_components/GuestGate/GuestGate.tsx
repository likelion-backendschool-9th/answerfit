"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { isMemberOnly, PATHS } from "@/app/_lib/paths";

/**
 * 비회원에게만 그린다. 회원 전용 화면 링크를 누르면 그 화면 대신 로그인 모달을 띄운다.
 * 서버 가드(requireMember)의 redirect로 /login에 가면 모달 가로채기가 걸리지 않아 전체 로그인 페이지가 뜨기 때문이다.
 * 새 탭 열기(보조 키·가운데 클릭)는 건드리지 않는다. 그 경우는 서버 가드가 로그인 페이지로 보낸다.
 */
export function GuestGate() {
  const router = useRouter();

  useEffect(() => {
    function onClick(event: MouseEvent) {
      if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      const anchor = event.target instanceof Element ? event.target.closest("a[href]") : null;
      if (!(anchor instanceof HTMLAnchorElement) || (anchor.target && anchor.target !== "_self")) return;
      const url = new URL(anchor.href);
      if (url.origin !== location.origin || !isMemberOnly(url.pathname)) return;
      // 캡처 단계에서 막아 next/link가 원래 화면으로 이동하지 못하게 한다
      event.preventDefault();
      event.stopPropagation();
      router.push(`${PATHS.login}?next=${encodeURIComponent(url.pathname + url.search)}`);
    }
    window.addEventListener("click", onClick, true);
    return () => window.removeEventListener("click", onClick, true);
  }, [router]);

  return null;
}
