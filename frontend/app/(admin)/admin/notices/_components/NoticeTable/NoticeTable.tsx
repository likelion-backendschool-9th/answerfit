"use client";

import { useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { noticeDate } from "@/features/notice/date";
import { deleteNotice } from "@/features/notice/actions";
import type { NoticeItem } from "@/features/notice/api";
import { ConfirmDialog } from "../../../_components/ConfirmDialog/ConfirmDialog";
import styles from "./NoticeTable.module.css";

export function NoticeTable({ items }: { items: NoticeItem[] }) {
  const router = useRouter();
  const [target, setTarget] = useState<NoticeItem | null>(null);
  return (
    <>
      <div className={styles.scroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              <th>제목</th>
              <th className={styles.date}>작성일</th>
              <th className={styles.views}>조회</th>
              <th className={styles.tools}>
                <span className={styles.hidden}>관리</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {items.map((notice) => (
              <tr key={notice.id}>
                <td>
                  <Link href={`/notices/${notice.id}`} prefetch={false} className={styles.title}>
                    {notice.title}
                  </Link>
                </td>
                <td className={styles.muted}>
                  <time dateTime={notice.createdAt}>{noticeDate(notice.createdAt)}</time>
                </td>
                <td className={styles.number}>{notice.views.toLocaleString("ko-KR")}</td>
                <td className={styles.action}>
                  <Link href={`/notices/${notice.id}/edit`} prefetch={false} className={styles.button} aria-label={`${notice.title} 수정`}>
                    수정
                  </Link>
                  <button type="button" className={`${styles.button} ${styles.danger}`} aria-label={`${notice.title} 삭제`} onClick={() => setTarget(notice)}>
                    삭제
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <ConfirmDialog
        open={target !== null}
        title="공지를 지울까요?"
        description={`"${target?.title ?? ""}"와 댓글이 함께 지워지고 되돌릴 수 없어요.`}
        action="삭제"
        run={() => deleteNotice(target!.id)}
        onClose={() => setTarget(null)}
        onDone={() => router.refresh()}
      />
    </>
  );
}
