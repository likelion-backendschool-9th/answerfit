import Link from "next/link";
import { ButtonLink } from "@/components/ui/Button/Button";
import { Pagination } from "@/components/ui/Pagination/Pagination";
import { listNotices } from "@/features/notice/api";
import { requireMember } from "@/features/session/guard";
import styles from "../archive/page.module.css";
import table from "../my/interviews/_components/RecordTable/RecordTable.module.css";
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
        <h1 className={styles.title}>공지사항</h1>
        {session.role === "admin" && <ButtonLink href="/notices/new" size="lg">글쓰기</ButtonLink>}
      </div>
      {result.items.length === 0 ? <p className={styles.empty}>등록된 공지가 없어요.</p> : (
        <div className={table.scroll}>
          <table className={table.table}>
            <thead><tr><th scope="col">제목</th><th scope="col">작성일</th><th scope="col">조회수</th></tr></thead>
            <tbody>
              {result.items.map((item) => (
                <tr key={item.id}>
                  <td><Link href={`/notices/${item.id}`} prefetch={false} className={table.title}>{item.title}</Link></td>
                  <td><time dateTime={item.createdAt}>{noticeDate(item.createdAt)}</time></td>
                  <td>{item.views.toLocaleString("ko-KR")}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <Pagination page={result.page} pages={result.pages} href={(target) => `/notices?page=${target}`} />
    </>
  );
}
