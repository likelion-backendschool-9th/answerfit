"use client";

import { useEffect, useRef, useState, useTransition, type FormEvent } from "react";
import { useRouter } from "next/navigation";
import { Button, ButtonLink } from "@/components/ui/Button/Button";
import { Icon } from "@/components/ui/Icon/Icon";
import { Modal } from "@/components/ui/Modal/Modal";
import dialog from "../../NoticeDialog.module.css";
import { addNoticeComment, deleteNotice, recordNoticeView } from "@/features/notice/actions";
import type { NoticeComment } from "@/features/notice/api";
import formStyle from "../../NoticeForm.module.css";
import styles from "../../NoticeDetail.module.css";
import { noticeDate } from "@/features/notice/date";

type Props = { id: string; createdAt: string; content: string; views: number; comments: NoticeComment[]; canManage: boolean };

export function NoticeDiscussion({ id, createdAt, content, views, comments, canManage }: Props) {
  const router = useRouter();
  const [total, setTotal] = useState(views);
  const [viewError, setViewError] = useState(false);
  const [entries, setEntries] = useState(comments);
  const [postedId, setPostedId] = useState<string>();
  const postedComment = useRef<HTMLLIElement>(null);

  useEffect(() => {
    if (!postedId) return;
    postedComment.current?.scrollIntoView({ block: "center" });
    postedComment.current?.focus({ preventScroll: true });
  }, [postedId]);
  const [open, setOpen] = useState(false);
  const [deleteError, setDeleteError] = useState<string>();
  const [deleting, startDelete] = useTransition();
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();

  useEffect(() => {
    let visible = true;
    // The router can keep this page mounted while hiding it. Count each time it becomes visible.
    const timer = setTimeout(() => {
      setViewError(false);
      void recordNoticeView(id).then(
        (count) => { if (visible) setTotal(count); },
        () => { if (visible) setViewError(true); },
      );
    }, 0);
    return () => {
      visible = false;
      clearTimeout(timer);
    };
  }, [id]);

  function closeDelete() {
    setOpen(false);
    setDeleteError(undefined);
  }

  function confirmDelete() {
    startDelete(async () => {
      try {
        const result = await deleteNotice(id);
        if (result.error) return setDeleteError(result.error);
        closeDelete();
        router.replace("/notices");
      } catch {
        setDeleteError("공지를 삭제하지 못했어요.");
      }
    });
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const text = String(new FormData(form).get("content") ?? "");
    setError(undefined);
    startTransition(async () => {
      try {
        const result = await addNoticeComment(id, text);
        if (!result.comment) return setError(result.error);
        const comment = result.comment;
        setEntries((current) => [...current, comment]);
        setPostedId(comment.id);
        form.reset();
      } catch {
        setError("댓글을 저장하지 못했어요.");
      }
    });
  }

  return (
    <>
      <div className={styles.info}>
        <p><time dateTime={createdAt}>{noticeDate(createdAt)}</time> · <span aria-live="polite">조회수 {total.toLocaleString("ko-KR")}</span></p>
      {canManage && (
        <div className={styles.actions}>
          <ButtonLink className={styles.edit} variant="outline" href={`/notices/${id}/edit`}>수정</ButtonLink>
          <Button variant="dangerText" onClick={() => setOpen(true)}><Icon name="trash" size={18} /> 삭제</Button>
          <Modal open={open} size="sm" title="공지를 삭제할까요?" description="공지와 댓글이 함께 삭제돼요." onClose={closeDelete}>
            {deleteError && <p className={dialog.error} role="alert">{deleteError}</p>}
            <div className={dialog.buttons}>
              <Button variant="outline" onClick={closeDelete} disabled={deleting}>취소</Button>
              <Button variant="danger" onClick={confirmDelete} disabled={deleting}>{deleting ? "삭제 중" : "삭제"}</Button>
            </div>
          </Modal>
        </div>
      )}
      </div>
      {viewError && <p role="status">조회수를 갱신하지 못했어요.</p>}
      <article className={styles.body}>{content}</article>
      <ButtonLink href="/notices" variant="outline" className={styles.compactButton}>목록으로</ButtonLink>
      <section className={styles.comments} aria-labelledby="notice-comments">
        <h2 id="notice-comments" className={styles.commentTitle}>댓글 {entries.length}</h2>
        <form onSubmit={submit} className={formStyle.field}>
          <label htmlFor="notice-comment" className={formStyle.label}>댓글 작성</label>
          <div className={formStyle.box}><textarea id="notice-comment" className={formStyle.textarea} name="content" rows={3} maxLength={1000} required disabled={pending} /></div>
          {error && <p className={styles.error} role="alert">{error}</p>}
          <div className={styles.submit}><Button type="submit" className={styles.compactButton} disabled={pending}>댓글 등록</Button></div>
        </form>
        <ul>
          {entries.map((entry) => (
            <li key={entry.id} ref={entry.id === postedId ? postedComment : undefined} tabIndex={-1} className={styles.comment}>
              <div className={styles.commentMeta}><strong>{entry.author}</strong><time dateTime={entry.createdAt}>{noticeDate(entry.createdAt)}</time></div>
              <p className={styles.commentBody}>{entry.content}</p>
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}
