import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Experience, ExperienceInput } from "@/features/experience/types";

const save = vi.fn();
const remove = vi.fn();
vi.mock("@/features/experience/actions", () => ({ saveExperienceAction: (...args: unknown[]) => save(...args), removeExperienceAction: (...args: unknown[]) => remove(...args) }));
const { addressId, removeExperience, saveExperience, unconfirmed } = await import("@/features/experience/saver");
const { emptyExperience, newId } = await import("@/features/experience/rules");

/** 키가 같으면 먼저 만든 경험을 그대로 돌려주는 서버. lose번까지는 저장하고 응답을 잃는다 */
function server(lose = 0) {
  const rows = new Map<string, Experience>();
  const keys = new Map<string, string>();
  let next = 1;
  let calls = 0;
  save.mockImplementation(async (input: ExperienceInput, key?: string) => {
    const known = input.id ?? (key && keys.get(key));
    let saved = known ? rows.get(known)! : undefined;
    if (!saved || input.id !== null) {
      const id = known ?? String(next++);
      saved = { ...input, id, stories: input.stories.map((story) => ({ ...story, id: story.id ?? String(next++) })) };
      rows.set(id, saved);
      if (key) keys.set(key, id);
    }
    calls += 1;
    if (calls <= lose) throw new Error("응답을 잃음");
    return { saved };
  });
  remove.mockImplementation(async (id: string) => (rows.delete(id), {}));
  return rows;
}

const fresh = () => ({ ...emptyExperience(newId(), newId()), title: "A" });
const attempt = (experience: Experience) => saveExperience(experience).catch(() => ({ error: "실패" }));

beforeEach(() => {
  save.mockReset();
  remove.mockReset();
});

describe("첫 저장의 응답을 잃었을 때", () => {
  it("이어서 고쳐도 경험이 하나이고 고친 값이 남는다", async () => {
    const rows = server(1);
    const a = fresh();
    const edited = { ...a, organization: "학교" };
    const [first, second] = await Promise.all([attempt(a), attempt(edited)]);
    expect([first.error, second.error]).toEqual(["실패", undefined]);
    expect([...rows.values()].map(({ title, organization }) => [title, organization])).toEqual([["A", "학교"]]);
    expect(rows.get(addressId(a.id))?.stories).toHaveLength(1);
  });

  it("여러 번 잃어도 하나이고, 확인될 때까지 저장하려던 내용을 기억한다", async () => {
    const rows = server(2);
    const a = fresh();
    await attempt(a);
    const edited = { ...a, role: "팀장" };
    await attempt(edited);
    expect(unconfirmed(a.id)).toEqual(edited);
    expect((await attempt(edited)).error).toBeUndefined();
    expect([...rows.values()].map(({ role }) => role)).toEqual(["팀장"]);
    expect(unconfirmed(a.id)).toBeNull();
  });

  it("지우면 서버에 만들어진 경험까지 지운다", async () => {
    const rows = server(1);
    const a = fresh();
    await attempt(a);
    expect(rows.size).toBe(1);
    expect(await removeExperience(a.id)).toEqual({});
    expect(rows.size).toBe(0);
  });
});

describe("서버가 거절했을 때", () => {
  it("만들어지지 않았으니 다음 저장은 고친 값으로 새로 만든다", async () => {
    const a = fresh();
    save.mockResolvedValueOnce({ error: "거절", rejected: true });
    expect(await saveExperience(a)).toEqual({ error: "거절" });
    const rows = server();
    const edited = { ...a, title: "B" };
    expect((await saveExperience(edited)).error).toBeUndefined();
    expect([...rows.values()].map(({ title }) => title)).toEqual(["B"]);
    expect(save).toHaveBeenCalledTimes(2);
  });
});

it("다른 새 경험은 다른 키로 만든다", async () => {
  const rows = server();
  await Promise.all([saveExperience(fresh()), saveExperience(fresh())]);
  expect(rows.size).toBe(2);
  expect(new Set(save.mock.calls.map(([, key]) => key)).size).toBe(2);
});
