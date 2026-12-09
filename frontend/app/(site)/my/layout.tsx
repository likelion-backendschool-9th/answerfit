import { Suspense, type ReactNode } from "react";
import { TopBar } from "@/app/_components/TopBar/TopBar";
import { PATHS } from "@/app/_lib/paths";
import { getSidebarProfile } from "@/features/member/api";
import { getSession } from "@/features/session/session";
import { SideNav } from "./_components/SideNav/SideNav";
import styles from "./layout.module.css";

export default function MyLayout({ children }: { children: ReactNode }) {
  return (
    <>
      <TopBar current={PATHS.my} />
      <div className={styles.layout}>
        <div className={styles.side}>
          <Suspense>
            <Side />
          </Suspense>
        </div>
        <div className={styles.content}>
          <Suspense>{children}</Suspense>
        </div>
      </div>
    </>
  );
}

async function Side() {
  const session = await getSession();
  if (!session) return null;
  const profile = await getSidebarProfile(session);
  return <SideNav nickname={profile.nickname} email={profile.email} photoVersion={profile.photoVersion} admin={session.role === "admin"} />;
}
