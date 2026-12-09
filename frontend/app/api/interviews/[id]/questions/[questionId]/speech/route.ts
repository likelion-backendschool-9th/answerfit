import { fileRequest } from "@/features/storage/api";

/** 질문을 읽은 서버 음성. 실패하면 화면이 브라우저 음성으로 대신 읽는다 */
export async function GET(request: Request, { params }: { params: Promise<{ id: string; questionId: string }> }) {
  const { id, questionId } = await params;
  // 시연 면접은 문자열 ID를 쓰고, API 모드에서는 백엔드가 숫자 ID를 검증한다.
  if (!/^[a-zA-Z0-9_-]+$/.test(id) || !/^[a-zA-Z0-9_-]+$/.test(questionId)) return new Response(null, { status: 404 });
  return fileRequest(request, `/api/v1/interviews/${id}/questions/${questionId}/speech`);
}
