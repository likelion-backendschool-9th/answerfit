import Link from "next/link";
import { requireMember } from "@/features/session/guard";
import { getNotice } from "@/features/notice/api";
import styles from "../NoticeDetail.module.css";
import { NoticeDiscussion } from "../_components/NoticeDiscussion/NoticeDiscussion";

export default async function NoticePage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const session = await requireMember(`/notices/${id}`);
  const { notice, content, comments } = await getNotice(id);
  return (
    <>
      <nav aria-label="현재 위치"><Link href="/notices" className={styles.crumb}>공지사항</Link></nav>
      <p className={styles.category}>공지</p>
      <h1 className={styles.title}>{notice.title}</h1>
      <NoticeDiscussion key={id} id={id} createdAt={notice.createdAt} content={content} views={notice.views} comments={comments} canManage={session.role === "admin"} />
    </>
  );
}
