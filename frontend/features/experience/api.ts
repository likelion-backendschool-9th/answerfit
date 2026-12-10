import "server-only";
import { listDemoExperiences, removeDemoExperience, saveDemoExperience } from "@/demo/experiences";
import { getDataMode } from "@/demo/mode";
import { requireMember } from "@/features/session/guard";
import { getAccessToken } from "@/features/session/session";
import { ApiError, callBackend } from "@/lib/backend-http";
import { filterExperiences } from "./rules";
import type { Experience, ExperienceHits, ExperienceInput, Story } from "./types";

/** 경험 정리 API(docs/backend/document/README.md). ID는 서버의 숫자이고, 화면은 문자열로 다룬다 */
const BASE = "/api/v1/experiences";
const itemPath = (id: string) => `${BASE}/${encodeURIComponent(id)}`;
const call = async <T>(path: string, method = "GET", body?: object, headers?: Record<string, string>) => callBackend<T>(path, { method, body, headers, token: await getAccessToken() });

type ServerExperience = Omit<Experience, "id" | "stories"> & { id: number; stories: (Omit<Story, "id"> & { id: number })[] };

const fromServer = ({ id, stories, ...rest }: ServerExperience): Experience => ({ ...rest, id: String(id), stories: stories.map((story) => ({ ...story, id: String(story.id) })) });

/** 본문에는 경험 ID를 넣지 않는다(주소에 있다. undefined는 JSON에서 빠진다). 역량 행 ID는 새 행이면 null */
const toServer = (input: ExperienceInput) => ({ ...input, id: undefined, stories: input.stories.map((story) => ({ ...story, id: story.id === null ? null : Number(story.id) })) });

export async function getExperiences(): Promise<Experience[]> {
  await requireMember();
  if ((await getDataMode()) === "mock") return listDemoExperiences();
  return (await call<ServerExperience[]>(BASE)).map(fromServer);
}

/** 서버가 동의어·한영 자판·오타까지 넓혀 찾은 경험 ID. 데모는 글자 그대로만 찾는다 */
export async function searchExperiences(query: string): Promise<ExperienceHits> {
  await requireMember();
  if ((await getDataMode()) === "mock") {
    return { ids: filterExperiences(await listDemoExperiences(), { type: null, keyword: "", query }).map(({ id }) => id), interpretedKeyword: null };
  }
  const hits = await call<{ ids: number[]; interpretedKeyword: string | null }>(`${BASE}/search?${new URLSearchParams({ q: query })}`);
  return { ids: hits.ids.map(String), interpretedKeyword: hits.interpretedKeyword };
}

/** id가 null이면 POST로 만들고, 있으면 PUT으로 통째로 바꾼다. 서버 ID가 붙은 경험을 돌려준다. 같은 key로 다시 만들면 먼저 만든 경험을 받는다 */
export async function saveExperience(input: ExperienceInput, key: string = crypto.randomUUID()): Promise<Experience> {
  await requireMember();
  if ((await getDataMode()) === "mock") return saveDemoExperience(input, key);
  const saved = input.id === null ? await call<ServerExperience>(BASE, "POST", toServer(input), { "Idempotency-Key": key }) : await call<ServerExperience>(itemPath(input.id), "PUT", toServer(input));
  return fromServer(saved);
}

/** 이미 지워진 경험이면 백엔드가 404를 준다. 지우려던 결과와 같으니 성공으로 본다 */
export async function removeExperience(id: string) {
  await requireMember();
  if ((await getDataMode()) === "mock") return removeDemoExperience(id);
  try {
    await call(itemPath(id), "DELETE");
  } catch (error) {
    if (!(error instanceof ApiError && error.status === 404)) throw error;
  }
}
