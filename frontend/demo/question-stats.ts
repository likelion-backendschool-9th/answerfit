import "server-only";
import type { QuestionStat, StatsKind } from "@/features/admin/types";
import { listDemoBank } from "./question";

const RANGE_SCALE: Record<number, number> = { 7: 1, 30: 4, 90: 11 };
const EXPERIENCE_UNITS = ["U2", "U1", "U4", "U3", "U5", "ITD-J01", "ITD-B-문제해결능력"];

/** 시연용 질문 통계. 순서로 값을 정해 볼 때마다 같다 */
export async function demoQuestionStats(kind: StatsKind, days: number): Promise<QuestionStat[]> {
  const scale = RANGE_SCALE[days] ?? 1;
  const stat = (index: number, base: Omit<QuestionStat, "asked" | "answered" | "evasive" | "scored" | "averageScore">): QuestionStat => {
    const asked = Math.max(1, Math.round((18 - index * 2) * scale));
    const answered = asked - (index % 3);
    return { ...base, asked, answered, evasive: Math.round(answered * ((index % 4) * 0.07)), scored: answered, averageScore: 82 - index * 4 - (index % 2) * 3 };
  };
  if (kind === "experience") return EXPERIENCE_UNITS.map((key, index) => stat(index, { key, code: null, content: null }));
  const bank = (await listDemoBank()).filter((question) => question.kind === kind).slice(0, 8);
  return bank.map((question, index) => stat(index, { key: question.id, code: question.code, content: question.text }));
}
