import { fileRequest } from "@/features/storage/api";

/** 답변하는 동안 따로 녹음한 WAV를 올린다. 서버가 글자로 바꾼 뒤 지운다(#137) */
export async function PUT(request: Request, { params }: { params: Promise<{ id: string; questionId: string }> }) {
  const { id, questionId } = await params;
  if (!/^[a-zA-Z0-9_-]+$/.test(id) || !/^[a-zA-Z0-9_-]+$/.test(questionId)) return new Response(null, { status: 404 });
  return fileRequest(request, `/api/v1/interviews/${id}/questions/${questionId}/audio`, true);
}
