import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Experience, ExperienceInput } from "@/features/experience/types";

const save = vi.fn();
const remove = vi.fn();
vi.mock("@/features/experience/actions", () => ({ saveExperienceAction: (...args: unknown[]) => save(...args), removeExperienceAction: (...args: unknown[]) => remove(...args) }));
const { addressId, removeExperience, removeExperiences, saveExperience, unconfirmed } = await import("@/features/experience/saver");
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

describe("경험 여러 개 삭제", () => {
  it("일부 요청이 실패해도 나머지를 삭제하고, 실패한 경험만 재시도할 수 있다", async () => {
    remove.mockResolvedValueOnce({})
      .mockResolvedValueOnce({ error: "삭제 권한이 없어요." })
      .mockRejectedValueOnce(new Error("응답을 잃음"))
      .mockResolvedValueOnce({});
    const ids = ["1", "2", "3", "4", "4"];

    const result = await removeExperiences(ids);
    expect(result.removed).toEqual(["1", "4"]);
    expect(result.errors).toEqual(["삭제 권한이 없어요.", "삭제하지 못했어요. 다시 시도해 주세요."]);
    expect(remove.mock.calls).toEqual([["1"], ["2"], ["3"], ["4"]]);

    remove.mockClear().mockResolvedValue({});
    expect(await removeExperiences(ids.filter((id) => !result.removed.includes(id)))).toEqual({ removed: ["2", "3"], errors: [] });
    expect(remove.mock.calls).toEqual([["2"], ["3"]]);
  });

  it("첫 저장과 겹쳐도 서버 ID를 받아 삭제한다", async () => {
    const rows = server();
    const a = fresh();
    const b = fresh();
    const first = saveExperience(a);
    const second = saveExperience(b);

    expect(await removeExperiences([a.id, b.id])).toEqual({ removed: [a.id, b.id], errors: [] });
    await Promise.all([first, second]);
    expect(remove.mock.calls).toEqual([[addressId(a.id)], [addressId(b.id)]]);
    expect(rows.size).toBe(0);
  });
});
