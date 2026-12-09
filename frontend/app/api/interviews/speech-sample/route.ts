import { fileRequest } from "@/features/storage/api";

/** 면접 준비 화면의 목소리 미리 듣기 음성 */
export async function GET(request: Request) {
  // 고른 목소리·속도(voice, speed)를 그대로 넘긴다
  return fileRequest(request, `/api/v1/interviews/speech-sample${new URL(request.url).search}`);
}
