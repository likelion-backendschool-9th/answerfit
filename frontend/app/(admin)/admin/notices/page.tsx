import type { Metadata } from "next";
import { ButtonLink } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { Pagination } from "@/components/ui/Pagination/Pagination";
import { todayInSeoul } from "@/features/interview/setup";
import { listNotices } from "@/features/notice/api";
import { requireAdmin } from "@/features/session/guard";
import { AdminPage } from "../_components/AdminPage/AdminPage";
import { NoticeTable } from "./_components/NoticeTable/NoticeTable";
import styles from "./page.module.css";

export const metadata: Metadata = { title: "공지사항" };

type Props = { searchParams: Promise<{ page?: string }> };

/** 작성·수정은 회원 화면의 폼(/notices/new, /notices/{id}/edit)을 쓴다 */
export default async function AdminNoticesPage({ searchParams }: Props) {
  const requested = Number((await searchParams).page);
  const page = Number.isInteger(requested) && requested > 0 ? Math.min(requested, 2_147_483_647) : 1;
  await requireAdmin(`/admin/notices?page=${page}`);
  const result = await listNotices(page);
  return (
    <AdminPage title="공지사항" description="회원에게 보이는 공지를 최근 것부터 보고, 새로 쓰거나 고치고 지워요." today={todayInSeoul(new Date())}>
      <div className={styles.toolbar}>
        <ButtonLink href="/notices/new" size="lg">
          <Icon name="pencil" size={18} /> 새 공지
        </ButtonLink>
      </div>
      {result.items.length > 0 ? <NoticeTable items={result.items} /> : <p className={styles.empty}>등록된 공지가 없어요.</p>}
      <div className={styles.footer}>
        <Pagination page={result.page} pages={result.pages} href={(target) => `/admin/notices?page=${target}`} variant="boxed" />
      </div>
    </AdminPage>
  );
}
