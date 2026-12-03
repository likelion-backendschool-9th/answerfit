import "server-only";
import { cookies } from "next/headers";
import type { CategoryScore, Learning } from "@/features/member/learning";
import type { LinkedLogin, Profile } from "@/features/member/types";
import { DEMO_PASSWORD, renameDemoMember } from "./auth";
import { readDemoSession, writeDemoSession } from "./session";
import { clearStore } from "./store";

const LINKS = "demo-links";

/** attempts: 이번 달 응시 횟수. 3개월은 3배, 전체는 6배로 본다 */
const CATEGORIES: [name: string, month: number, last: number, quarter: number, before: number, all: number, attempts: number][] = [
  ["운영체제", 72, 70, 70, 67, 69, 6],
  ["네트워크", 81, 76, 77, 71, 74, 5],
  ["데이터베이스", 64, 66, 65, 63, 65, 7],
  ["자료구조", 76, 71, 73, 70, 72, 4],
  ["알고리즘", 58, 55, 57, 56, 57, 3],
  ["웹", 70, 68, 69, 66, 68, 5],
  ["보안", 66, 60, 63, 58, 61, 2],
  ["디자인 패턴", 74, 72, 72, 71, 71, 2],
];

export const demoLearning = (): Learning => ({
  streakDays: 5,
  categories: {
    month: CATEGORIES.map(([name, score, previous, , , , attempts]): CategoryScore => ({ name, score, previous, attempts })),
    quarter: CATEGORIES.map(([name, , , score, previous, , attempts]): CategoryScore => ({ name, score, previous, attempts: attempts * 3 })),
    all: CATEGORIES.map(([name, , , , , score, attempts]): CategoryScore => ({ name, score, previous: null, attempts: attempts * 6 })),
  },
});

async function readLinks(): Promise<LinkedLogin[]> {
  const raw = (await cookies()).get(LINKS)?.value;
  const on = raw === undefined ? ["github"] : raw.split(",");
  return [
    { provider: "google", label: "구글", account: on.includes("google") ? "jiwoo@gmail.com" : null },
    { provider: "github", label: "GitHub", account: on.includes("github") ? "jiwoo@example.com" : null },
    { provider: "kakao", label: "카카오", account: on.includes("kakao") ? "jiwoo@kakao.com" : null },
  ];
}

export async function demoProfile(): Promise<Profile | null> {
  const session = await readDemoSession();
  // 시연 회원은 이메일로도 로그인할 수 있어 비밀번호가 있다
  return session && { nickname: session.nickname, email: session.email, hasPassword: true, links: await readLinks(), photoVersion: null };
}

export async function updateDemoNickname(nickname: string) {
  const session = await readDemoSession();
  if (!session) return;
  await writeDemoSession({ ...session, nickname });
  await renameDemoMember(session.email, nickname);
}

/** 시연 계정의 비밀번호는 실제로 바꾸지 않는다 */
export const isDemoPassword = (password: string) => password === DEMO_PASSWORD;

export async function setDemoLink(provider: string, linked: boolean) {
  const on = (await readLinks()).filter((link) => (link.provider === provider ? linked : link.account)).map((link) => link.provider);
  (await cookies()).set(LINKS, on.join(","), { path: "/", sameSite: "lax", httpOnly: true });
}

/** 시연 기록을 모두 지운다. 모드 선택은 남긴다 */
export async function clearDemoRecords() {
  await clearStore();
  const store = await cookies();
  for (const { name } of store.getAll()) if (name.startsWith("demo-") && name !== "demo-mode") store.delete(name);
}
