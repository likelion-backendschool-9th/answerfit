import Link from "next/link";
import { ButtonLink } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { Pagination } from "@/components/ui/Pagination/Pagination";
import { listNotices } from "@/features/notice/api";
import { requireMember } from "@/features/session/guard";
import styles from "./NoticeLayout.module.css";
import list from "./NoticeList.module.css";
import { noticeDate } from "./_components/notice-date";

type Props = { searchParams: Promise<{ page?: string }> };

export default async function Notices({ searchParams }: Props) {
  const requested = Number((await searchParams).page);
  const page = Number.isInteger(requested) && requested > 0 ? Math.min(requested, 2_147_483_647) : 1;
  const session = await requireMember(`/notices?page=${page}`);
  const result = await listNotices(page);
  return (
    <>
      <div className={styles.top}>
        <div>
          <h1 className={styles.title}>공지사항</h1>
          <p className={styles.description}>서비스 소식과 업데이트를 알려드려요.</p>
        </div>
        {session.role === "admin" && (
          <ButtonLink href="/notices/new" className={styles.write}>
            <span className={styles.adminTag} aria-hidden="true"><Icon name="lock" size={14} /> 관리자 전용</span>
            <span className={styles.writeText}><Icon name="pencil" size={18} /> 글쓰기</span>
          </ButtonLink>
        )}
      </div>
      {result.items.length === 0 ? <p className={styles.empty}>등록된 공지가 없어요.</p> : (
        <ul className={list.list}>
          {result.items.map((item) => (
            <li key={item.id} className={list.row}>
              <div className={list.text}>
                <Link href={`/notices/${item.id}`} prefetch={false} className={list.title}>{item.title}</Link>
                <p className={list.meta}><time dateTime={item.createdAt}>{noticeDate(item.createdAt)}</time> · 조회 {item.views.toLocaleString("ko-KR")}</p>
              </div>
              <span className={list.arrow}><Icon name="chevron" size={20} /></span>
            </li>
          ))}
        </ul>
      )}
      <Pagination page={result.page} pages={result.pages} href={(target) => `/notices?page=${target}`} />
    </>
  );
}
