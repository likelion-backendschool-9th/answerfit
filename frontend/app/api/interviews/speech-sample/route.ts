import { fileRequest } from "@/features/storage/api";

/** 면접 준비 화면의 목소리 미리 듣기 음성 */
export async function GET(request: Request) {
  return fileRequest(request, "/api/v1/interviews/speech-sample");
}
