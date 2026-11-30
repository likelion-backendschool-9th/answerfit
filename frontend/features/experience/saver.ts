import { removeExperienceAction, saveExperienceAction } from "./actions";
import { isNewId, newStoryIds } from "./rules";
import type { Experience, ExperienceInput } from "./types";

/*
 * 화면은 새 경험·역량 행에 임시 ID("new-…")를 쓴다. 처음 저장하면 서버가 ID를 주는데, 화면의 키(셀 상태, 포커스, 열린 패널)는
 * 임시 ID 그대로 두고 보낼 때만 서버 ID로 바꾼다. 짝은 이 탭이 열려 있는 동안 여기에 둔다.
 * 경험마다 저장을 하나씩 차례로 보낸다. 첫 POST가 끝나기 전에 고친 값이 또 POST되어 경험이 둘 생기는 것을 막는다.
 */
const serverIds = new Map<string, string>();
const queues = new Map<string, Promise<unknown>>();

const serverId = (id: string) => (isNewId(id) ? (serverIds.get(id) ?? null) : id);

/** 상세 주소에 쓸 ID. 저장한 경험이면 서버 ID, 아직이면 임시 ID 그대로다 */
export const addressId = (id: string) => serverId(id) ?? id;

function inOrder<T>(expId: string, task: () => Promise<T>): Promise<T> {
  const run = (queues.get(expId) ?? Promise.resolve()).then(task, task);
  queues.set(expId, run.catch(() => undefined));
  return run;
}

/** 경험을 저장한다. 같은 경험의 앞선 저장이 끝난 뒤, 그때까지 받은 서버 ID로 보낸다 */
export function saveExperience(experience: Experience): Promise<{ error?: string }> {
  return inOrder(experience.id, async () => {
    const input: ExperienceInput = { ...experience, id: serverId(experience.id), stories: experience.stories.map((story) => ({ ...story, id: serverId(story.id) })) };
    const { error, saved } = await saveExperienceAction(input);
    if (!saved) return { error };
    if (input.id === null) serverIds.set(experience.id, saved.id);
    for (const [index, id] of newStoryIds(input.stories, saved.stories)) serverIds.set(experience.stories[index].id, id);
    return {};
  });
}

/** 경험을 지운다. 저장 중이면 끝난 뒤 지우고, 서버에 없는 임시 경험이면 보낼 것이 없다 */
export function removeExperience(expId: string): Promise<{ error?: string }> {
  return inOrder(expId, async () => {
    const id = serverId(expId);
    return id === null ? {} : removeExperienceAction(id);
  });
}
