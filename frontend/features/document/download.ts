import type { DocumentFile } from "@/features/interview/types";

function safeName(value: string) {
  const name = value.replace(/[\/\\\x00-\x1f\x7f]/g, "_").trim();
  return name && name !== "." && name !== ".." ? name : undefined;
}

/** 서버의 UTF-8 원본 이름을 우선하고, 기존 ASCII 헤더도 받는다. */
function originalName(header: string | null) {
  if (!header) return;
  const extended = /(?:^|;)\s*filename\*\s*=\s*(?:"([^"]*)"|([^;]*))/i.exec(header);
  const encoded = /^(?:UTF-8)'[^']*'(.*)$/i.exec((extended?.[1] ?? extended?.[2] ?? "").trim());
  if (encoded) {
    try { const name = safeName(decodeURIComponent(encoded[1])); if (name) return name; }
    catch { /* 잘못 인코딩한 헤더는 다음 후보를 쓴다. */ }
  }
  const plain = /(?:^|;)\s*filename\s*=\s*(?:"((?:\\.|[^"\\])*)"|([^;]*))/i.exec(header);
  const name = plain?.[1]?.replace(/\\(.)/g, "$1") ?? plain?.[2];
  return name ? safeName(name) : undefined;
}

/** 다운로드 실패는 원래 화면에서 안내하고, 성공한 원본만 파일로 저장한다. */
export async function downloadDocument(id: string, name: string, kind: DocumentFile["kind"]) {
  const response = await fetch(`/api/documents/${encodeURIComponent(id)}/download`);
  if (!response.ok) {
    const result = await response.json().catch(() => null);
    throw new Error(result?.error?.detail ?? "원본을 내려받지 못했어요. 실제 API 모드와 연결 상태를 확인해 주세요.");
  }
  const url = URL.createObjectURL(await response.blob());
  const link = document.createElement("a");
  link.href = url;
  const extension = kind === "pdf" ? ".pdf" : kind === "link" ? ".url.txt" : ".txt";
  const fallback = name.toLowerCase().endsWith(extension) ? name : name + extension;
  link.download = originalName(response.headers.get("Content-Disposition")) ?? safeName(fallback) ?? `document${extension}`;
  try { link.click(); }
  finally { setTimeout(() => URL.revokeObjectURL(url), 1000); }
}
