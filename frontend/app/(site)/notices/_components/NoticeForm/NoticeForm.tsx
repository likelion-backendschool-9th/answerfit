"use client";

import { useActionState, useState } from "react";
import { Button, ButtonLink } from "@/components/ui/Button/Button";
import { TextField } from "@/components/ui/TextField/TextField";
import { saveNotice } from "@/features/notice/actions";
import styles from "@/features/question/components/QuestionForm/QuestionForm.module.css";
import page from "../../../archive/page.module.css";

export function NoticeForm({ id = null, title = "", content = "" }: { id?: string | null; title?: string; content?: string }) {
  const [draftTitle, setTitle] = useState(title);
  const [draftContent, setContent] = useState(content);
  const [state, submit, pending] = useActionState(saveNotice.bind(null, id), {});
  return (
    <>
      <h1 className={page.title}>{id ? "공지 수정" : "공지 작성"}</h1>
      <form action={submit}>
        <TextField label="제목" name="title" value={draftTitle} onChange={(event) => setTitle(event.target.value)} required maxLength={200} />
        <div className={styles.field}>
          <label htmlFor="notice-content" className={styles.label}>본문</label>
          <div className={styles.box}><textarea id="notice-content" className={styles.textarea} name="content" rows={10} value={draftContent} onChange={(event) => setContent(event.target.value)} required maxLength={10000} /></div>
        </div>
        {state.error && <p role="alert">{state.error}</p>}
        <div className={page.top}>
          <ButtonLink variant="outline" size="lg" href={id ? `/notices/${id}` : "/notices"}>취소</ButtonLink>
          <Button type="submit" size="lg" disabled={pending}>{id ? "수정" : "등록"}</Button>
        </div>
      </form>
    </>
  );
}
