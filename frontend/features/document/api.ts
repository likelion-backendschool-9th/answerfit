import "server-only";
import { getDataMode } from "@/demo/mode";
import { requireMember } from "@/features/session/guard";
import { getAccessToken } from "@/features/session/session";
import { ApiError, callBackend } from "@/lib/backend-http";

export async function analyzeGroup(id: string) {
  await requireMember();
  if ((await getDataMode()) === "mock") throw new ApiError(409, undefined, "서류 분석은 개발 모드(실제 API)에서 사용할 수 있어요.");
  if (!/^[1-9][0-9]{0,18}$/.test(id)) throw new ApiError(400, undefined, "서류 그룹을 확인해 주세요.");
  await callBackend(`/api/v1/document-groups/${id}/analysis`, { method: "POST", token: await getAccessToken() });
}
