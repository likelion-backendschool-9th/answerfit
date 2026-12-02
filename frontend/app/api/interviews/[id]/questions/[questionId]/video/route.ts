import { fileRequest } from "@/features/storage/api";
async function video(request: Request, { params }: { params: Promise<{ id: string; questionId: string }> }) {
  const { id, questionId } = await params;
  // 시연 면접은 문자열 ID를 쓰고, API 모드에서는 백엔드가 숫자 ID를 검증한다.
  if (!/^[a-zA-Z0-9_-]+$/.test(id) || !/^[a-zA-Z0-9_-]+$/.test(questionId)) return new Response(null, { status: 404 });
  const query = new URL(request.url).searchParams.get("download") === "true" ? "?download=true" : "";
  return fileRequest(request, `/api/v1/interviews/${id}/questions/${questionId}/video${query}`, true);
}
export { video as GET, video as PUT };
