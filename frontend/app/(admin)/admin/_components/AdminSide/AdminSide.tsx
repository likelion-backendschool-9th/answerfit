"use client";

import Image from "next/image";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Wordmark } from "@/app/_components/Wordmark/Wordmark";
import { PATHS } from "@/app/_lib/paths";
import { Icon } from "@/components/ui/Icon/Icon";
import { logoutAction } from "@/features/auth/actions";
import styles from "./AdminSide.module.css";

type Props = { nickname: string; email: string; count: number };

export function AdminSide({ nickname, email, count }: Props) {
  const pathname = usePathname();
  const item = (href: string, label: string, badge = 0) => (
    <li>
      <Link href={href} className={styles.item} aria-current={pathname === href ? "page" : undefined}>
        {label}
        {badge > 0 && (
          <span className={styles.badge}>
            {badge}
            <span className={styles.hidden}>개 처리 대기</span>
          </span>
        )}
      </Link>
    </li>
  );
  return (
    <div className={styles.side}>
      <Link href={PATHS.adminQuestions} className={styles.brand} aria-label="ANSWERFIT 관리자">
        <Image src="/brand/logo-light.png" alt="" width={28} height={28} className={styles.logo} />
        <Wordmark tone="dark" />
        <span className={styles.tag}>ADMIN</span>
      </Link>
      <nav aria-label="관리자 메뉴" className={styles.nav}>
        <ul className={styles.menu}>{item(PATHS.admin, "대시보드")}</ul>
        <p className={styles.group}>관리</p>
        <ul className={styles.menu}>
          {item(PATHS.adminMembers, "회원 관리")}
          {item(PATHS.adminQuestions, "질문 관리", count)}
          {item(PATHS.adminNotices, "공지사항")}
          {item(PATHS.adminMessages, "메시지 보내기")}
          {item(PATHS.adminAiTokens, "AI 모델·비용")}
          {item(PATHS.adminAdmins, "관리자 계정")}
        </ul>
        <p className={styles.group}>통계</p>
        <ul className={styles.menu}>
          {item(PATHS.adminUsage, "이용 통계")}
          {item(PATHS.adminQuestionStats, "질문 통계")}
        </ul>
        <p className={styles.group}>기록</p>
        <ul className={styles.menu}>
          {item(PATHS.adminAuditLogs, "관리자 이력")}
          {item(PATHS.adminErrorLogs, "오류 로그")}
        </ul>
      </nav>
      <div className={styles.bottom}>
        <div className={styles.profile}>
          <span className={styles.avatar} />
          <div className={styles.who}>
            <p className={styles.name}>{nickname}</p>
            <p className={styles.email}>{email}</p>
          </div>
        </div>
        <Link href={PATHS.home} className={styles.link}>
          <Icon name="arrow" size={18} /> 서비스 화면으로
        </Link>
        <form action={logoutAction}>
          <button type="submit" className={styles.link}>
            <Icon name="logout" size={18} /> 로그아웃
          </button>
        </form>
      </div>
    </div>
  );
}
