import "server-only";
import type { AdminAccount } from "@/features/admin/types";
import { todayInSeoul } from "@/features/interview/setup";
import { ApiError } from "@/lib/backend-http";
import { demoDate } from "./clock";
import { listDemoMembers } from "./members";
import { DEMO_ADMIN } from "./session";
import { readStore, writeStore } from "./store";

const ADMINS = "admins";
/** 목업에서 로그인한 관리자. 회원 목록에는 없다 */
const SELF_ID = "admin";

type Stored = Omit<AdminAccount, "self">;

const defaults = (): Stored[] => [
  { id: SELF_ID, nickname: DEMO_ADMIN.nickname, email: DEMO_ADMIN.email, grantedOn: null, grantedBy: null },
  { id: "jiho", nickname: "지호", email: "jiho@example.com", grantedOn: demoDate("2026-11-02"), grantedBy: DEMO_ADMIN.nickname },
];
const readAdmins = () => readStore(ADMINS, defaults());

export async function listDemoAdmins(): Promise<AdminAccount[]> {
  return (await readAdmins()).map((admin) => ({ ...admin, self: admin.id === SELF_ID }));
}

/** 백엔드와 같은 규칙과 문장으로 거절한다(docs/backend/user/admin-roles.md) */
export async function grantDemoAdmin(email: string) {
  const admins = await readAdmins();
  const member = (await listDemoMembers()).find((row) => row.email.toLowerCase() === email.trim().toLowerCase());
  if (!member) throw new ApiError(404, "BACKEND-BUSINESS-103", "존재하지 않는 회원입니다.");
  if (admins.some((admin) => admin.id === member.id)) throw new ApiError(409, "BACKEND-BUSINESS-118", "이미 관리자인 회원이에요.");
  if (member.suspension) throw new ApiError(409, "BACKEND-BUSINESS-115", "이미 이용 정지된 회원이에요.");
  const grantedOn = todayInSeoul(new Date());
  await writeStore(ADMINS, [...admins, { id: member.id, nickname: member.nickname, email: member.email, grantedOn, grantedBy: DEMO_ADMIN.nickname }]);
}

export async function revokeDemoAdmin(id: string) {
  if (id === SELF_ID) throw new ApiError(409, "BACKEND-BUSINESS-117", "자기 자신은 관리자에서 해제할 수 없어요.");
  const admins = await readAdmins();
  if (!admins.some((admin) => admin.id === id)) throw new ApiError(409, "BACKEND-BUSINESS-119", "관리자가 아닌 회원이에요.");
  await writeStore(ADMINS, admins.filter((admin) => admin.id !== id));
}
