"use client";
import { useState } from "react";
import { useRouter } from "next/navigation";
import { Button } from "@/components/ui/Button/Button";
import { TextField } from "@/components/ui/TextField/TextField";
import { SelectField } from "@/components/ui/SelectField/SelectField";
import styles from "./DocumentGroupForm.module.css";

export function DocumentGroupForm({ onClose, onCreated }: { onClose: () => void; onCreated?: (id: string) => void }) {
  const router = useRouter();
  const [rows, setRows] = useState([{ id: 0, source: "FILE" }]);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  return <form className={styles.form} onSubmit={async (event) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const body = new FormData();
    const documents = rows.map(({ id, source }) => {
      const file = form.get(`file-${id}`);
      if (source === "FILE" && file instanceof File) body.append(`file-${id}`, file);
      return { title: form.get(`title-${id}`), type: form.get(`type-${id}`), source, text: form.get(`text-${id}`), url: form.get(`url-${id}`), filePart: `file-${id}` };
    });
    body.append("request", new Blob([JSON.stringify({ name: form.get("name"), interviewDate: form.get("date") || null, documents })], { type: "application/json" }));
    setPending(true); setError("");
    try {
      const response = await fetch("/api/document-groups", { method: "POST", body });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error?.detail ?? "서류를 저장하지 못했어요.");
      router.refresh(); onCreated?.(result.data.id); onClose();
    } catch (error) { setError(error instanceof Error ? error.message : "서류를 저장하지 못했어요."); }
    finally { setPending(false); }
  }}>
    <fieldset disabled={pending} className={styles.fields}>
      <TextField label="그룹 이름" name="name" maxLength={30} required />
      <TextField label="기업 면접일 (선택)" name="date" type="date" />
      <p>PDF는 파일당 5MiB까지 등록할 수 있어요. 원본을 저장한 뒤 서류 관리에서 분석을 시작해 주세요.</p>
      {rows.map(({ id, source }, index) => <fieldset className={styles.document} key={id}>
        <legend>서류 {index + 1}</legend>
        <TextField label="서류 제목" name={`title-${id}`} maxLength={200} required />
        <SelectField label="서류 종류" name={`type-${id}`} options={{ COVER_LETTER: "자기소개서", JOB_DESCRIPTION: "직무기술서", PORTFOLIO: "포트폴리오" }} />
        <SelectField label="등록 방식" value={source} onChange={(e) => setRows(rows.map(row => row.id === id ? { ...row, source: e.target.value } : row))} options={{ FILE: "PDF 업로드", TEXT: "텍스트 붙여넣기", URL: "링크" }} />
        {source === "FILE" && <TextField label="PDF 파일" type="file" name={`file-${id}`} accept="application/pdf,.pdf" required />}
        {source === "URL" && <TextField label="HTTP(S) 링크" type="url" name={`url-${id}`} maxLength={1000} required />}
        {source === "TEXT" && <label className={styles.fields}>서류 본문<textarea name={`text-${id}`} rows={8} maxLength={100000} required /></label>}
        {rows.length > 1 && <Button variant="outline" size="lg" onClick={() => setRows(rows.filter(row => row.id !== id))}>서류 제외</Button>}
      </fieldset>)}
      {rows.length < 10 && <Button variant="outline" onClick={() => setRows([...rows, { id: Math.max(...rows.map(row => row.id)) + 1, source: "FILE" }])}>서류 추가</Button>}
    </fieldset>
    {error && <p className={styles.error} role="alert">{error}</p>}
    <div className={styles.buttons}><Button variant="outline" onClick={onClose} disabled={pending}>취소</Button><Button type="submit" disabled={pending}>{pending ? "저장 중" : "그룹 등록"}</Button></div>
  </form>;
}
