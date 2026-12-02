import { fileRequest } from "@/features/storage/api";

const VOICES = ["male", "female"];
const SPEEDS = ["slow", "normal", "fast"];

/** 면접 준비 화면의 목소리 미리 듣기 음성. 정해 둔 값만 백엔드에 넘긴다 */
export async function GET(request: Request) {
  const params = new URL(request.url).searchParams;
  const voice = params.get("voice") ?? "male";
  const speed = params.get("speed") ?? "normal";
  if (!VOICES.includes(voice) || !SPEEDS.includes(speed)) return Response.json({ error: { detail: "목소리와 속도를 다시 골라 주세요." } }, { status: 400 });
  return fileRequest(request, `/api/v1/interviews/speech-sample?voice=${voice}&speed=${speed}`);
}
