import Link from "next/link";
import { requireMember } from "@/features/session/guard";
import { getNotice } from "@/features/notice/api";
import styles from "../../archive/[id]/page.module.css";
import { NoticeDiscussion } from "../_components/NoticeDiscussion/NoticeDiscussion";
import { noticeDate } from "../_components/notice-date";

export default async function NoticePage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const session = await requireMember(`/notices/${id}`);
  const { notice, content, comments } = await getNotice(id);
  return (
    <>
      <Link href="/notices" className={styles.crumb}>공지사항 목록</Link>
      <h1 className={styles.title}>{notice.title}</h1>
      <time dateTime={notice.createdAt}>{noticeDate(notice.createdAt)}</time>
      <NoticeDiscussion key={id} id={id} content={content} views={notice.views} comments={comments} canManage={session.role === "admin"} />
    </>
  );
}
