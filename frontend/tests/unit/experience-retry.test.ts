import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Experience, ExperienceInput } from "@/features/experience/types";

const api = vi.hoisted(() => ({ saveExperience: vi.fn(), removeExperience: vi.fn() }));
const store = vi.hoisted(() => new Map<string, unknown>());
vi.mock("server-only", () => ({}));
vi.mock("@/features/experience/api", () => api);
vi.mock("@/demo/store", () => ({
  readStore: async (key: string, fallback: unknown) => store.get(key) ?? fallback,
  writeStore: async (key: string, value: unknown) => void store.set(key, value),
}));
const { ApiError } = await import("@/lib/backend-http");
const { addressId, removeExperience, saveExperience } = await import("@/features/experience/saver");
const { listDemoExperiences, saveDemoExperience } = await import("@/demo/experiences");
const { emptyExperience, newId } = await import("@/features/experience/rules");

/** 키가 같으면 먼저 만든 경험을 그대로 돌려준다. failures는 요청 순서대로 낼 문제다(lost는 저장하고 응답을 잃음, 숫자는 저장하지 않고 그 상태로 거절) */
function server(...failures: ("lost" | number | null)[]) {
  const rows = new Map<string, Experience>();
  const keys = new Map<string, string>();
  api.saveExperience.mockImplementation(async (input: ExperienceInput, key: string) => {
    const failure = failures.shift();
    if (typeof failure === "number") throw new ApiError(failure, undefined, "거절");
    const id = input.id ?? keys.get(key) ?? String(rows.size + 1);
    if (input.id !== null || !rows.has(id)) rows.set(id, { ...input, id, stories: input.stories.map((story, index) => ({ ...story, id: story.id ?? `${id}-${index}` })) });
    if (input.id === null) keys.set(key, id);
    if (failure === "lost") throw new Error("응답을 잃음");
    return rows.get(id);
  });
  api.removeExperience.mockImplementation(async (id: string) => void rows.delete(id));
  return rows;
}

const fresh = (): Experience => ({ ...emptyExperience(newId(), newId()), title: "A", startedOn: "2025-01-01" });
const attempt = (experience: Experience) => saveExperience(experience).catch(() => ({ error: "실패" }));

beforeEach(() => {
  api.saveExperience.mockReset();
  api.removeExperience.mockReset();
  store.clear();
});

describe("첫 저장의 응답을 잃은 뒤 다시 보낸 요청이 거절되면", () => {
  it.each([401, 403, 408, 409, 429, 500])("%i이면 같은 키를 유지해 경험이 하나이고 고친 값이 남는다", async (status) => {
    const rows = server("lost", status);
    const a = fresh();
    const edited = { ...a, organization: "학교" };
    expect((await attempt(a)).error).toBe("실패");
    expect((await attempt(edited)).error).toBe("거절");
    expect((await attempt(edited)).error).toBeUndefined();
    expect([...rows.values()].map(({ organization }) => organization)).toEqual(["학교"]);
    expect(new Set(api.saveExperience.mock.calls.filter(([input]) => input.id === null).map(([, key]) => key)).size).toBe(1);
  });

  it("지우기도 확인될 때까지 실패로 두고, 확인되면 서버에서 지운다", async () => {
    const rows = server("lost", 401);
    const a = fresh();
    await attempt(a);
    expect(await removeExperience(a.id)).toEqual({ error: "거절" });
    expect(rows.size).toBe(1);
    expect(await removeExperience(a.id)).toEqual({});
    expect(rows.size).toBe(0);
  });
});

it("내용이 틀려 거절되면(400) 만들어지지 않은 것이므로 고친 값으로 새로 만든다", async () => {
  const rows = server(400);
  const a = fresh();
  expect((await attempt(a)).error).toBe("거절");
  expect((await attempt({ ...a, title: "B" })).error).toBeUndefined();
  expect([...rows.values()].map(({ title }) => title)).toEqual(["B"]);
  expect(addressId(a.id)).toBe("1");
});

it("시연 모드도 같은 키로 다시 만들면 먼저 저장된 경험을 바꾸지 않고 돌려준다", async () => {
  const input: ExperienceInput = { ...fresh(), id: null, stories: [{ id: null, keywords: [], content: "처음", result: "" }] };
  const made = await saveDemoExperience(input, "key-1");
  const edited = await saveDemoExperience({ ...made, title: "고침" }, "key-2");
  expect(await saveDemoExperience(input, "key-1")).toEqual(edited);
  expect((await listDemoExperiences()).filter(({ id }) => id === made.id)).toEqual([edited]);
});
