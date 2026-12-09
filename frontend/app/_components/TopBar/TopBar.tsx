import { Suspense, ViewTransition } from "react";
import Link from "next/link";
import { unstable_rethrow } from "next/navigation";
import { ProfilePhoto } from "@/features/member/components/ProfilePhoto/ProfilePhoto";
import { PATHS } from "@/app/_lib/paths";
import { Icon } from "@/components/ui/Icon/Icon";
import { getProfile } from "@/features/member/api";
import { profilePhotoUrl } from "@/features/member/photo";
import { getSessionOrNull } from "@/features/session/session";
import { cn } from "@/lib/cn";
import { BrandLogo } from "../BrandLogo/BrandLogo";
import { GuestGate } from "../GuestGate/GuestGate";
import { LoginLink } from "../LoginLink/LoginLink";
import { Notifications } from "../Notifications/Notifications";
import { ThemeToggle } from "../ThemeToggle/ThemeToggle";
import styles from "./TopBar.module.css";

const MENU = [
  { href: PATHS.newInterview, label: "모의면접" },
  { href: PATHS.archive, label: "질문 아카이브" },
  { href: PATHS.experiences, label: "경험 정리" },
  { href: PATHS.notices, label: "공지사항" },
];

/** 모든 화면의 머리글. 스크롤해도 위에 붙어 있다. 오른쪽은 로그인 여부에 따라 바뀐다 */
export function TopBar({ current }: { current: string }) {
  return (
    <header className={styles.bar}>
      <div className={styles.brand}>
        <BrandLogo iconSize={26} />
      </div>
      <nav className={styles.nav} aria-label="주 메뉴">
        {MENU.map(({ href, label }) => (
          <Link key={href} href={href} className={styles.link} aria-current={href === current ? "page" : undefined} transitionTypes={["nav-menu"]}>
            {label}
            {/* 메뉴끼리 옮겨 가면 이전 메뉴의 밑줄이 새 메뉴로 미끄러진다. 애니메이션은 globals.css의 nav-underline */}
            {href === current && (
              <ViewTransition name="nav-underline" share="nav-underline" default="none">
                <span className={styles.underline} aria-hidden="true" />
              </ViewTransition>
            )}
          </Link>
        ))}
      </nav>
      <div className={styles.icons}>
        <ThemeToggle />
        <span className={styles.divider} aria-hidden="true" />
        {/* 세션을 읽는 동안에는 비워 둔다. 회원에게 로그인 버튼이 잠깐 보이지 않게 하기 위해서다 */}
        <Suspense>
          <Account />
        </Suspense>
      </div>
    </header>
  );
}

/** 비회원은 로그인·회원가입, 회원은 알림·내 정보 아이콘을 본다 */
async function Account() {
  // 세션을 못 불러오면 비회원으로 보여 준다. 오류는 화면이 알린다
  const session = await getSessionOrNull();
  if (!session) {
    return (
      <>
        <GuestGate />
        <LoginLink className={`${styles.text} ${styles.login}`}>로그인</LoginLink>
        <Link href={PATHS.signup} className={styles.text}>
          회원가입
        </Link>
      </>
    );
  }
  // 사진을 못 불러와도 머리글은 그린다. 기본 프로필처럼 아이콘을 보인다
  const photoVersion = await getProfile().then(
    (profile) => profile.photoVersion,
    (error) => {
      unstable_rethrow(error);
      return null;
    },
  );
  return (
    <>
      <Notifications />
      <Link href={PATHS.my} className={cn(styles.icon, styles.avatar, session.role === "admin" && styles.admin)} aria-label={session.role === "admin" ? "내 정보 (관리자)" : "내 정보"}>
        {photoVersion ? <ProfilePhoto src={profilePhotoUrl(photoVersion)} alt="" size={36} className={styles.photo} /> : <Icon name="person" size={20} />}
      </Link>
    </>
  );
}
