import { removeExperienceAction, saveExperienceAction } from "./actions";
import { isNewId, newStoryIds } from "./rules";
import type { Experience, ExperienceInput } from "./types";

/*
 * 화면은 새 경험·역량 행에 임시 ID("new-…")를 쓴다. 처음 저장하면 서버가 ID를 주는데, 화면의 키(셀 상태, 포커스, 열린 패널)는
 * 임시 ID 그대로 두고 보낼 때만 서버 ID로 바꾼다. 짝은 이 탭이 열려 있는 동안 여기에 둔다.
 * 경험마다 저장을 하나씩 차례로 보낸다. 첫 POST가 끝나기 전에 고친 값이 또 POST되어 경험이 둘 생기는 것을 막는다.
 *
 * 첫 POST의 응답을 잃으면 서버에 만들어졌는지 알 수 없다. 그때는 처음 보낸 내용과 키를 그대로 다시 보내 서버 ID를 알아낸 뒤, 고친 값을 PUT한다.
 * 서버는 같은 키면 먼저 만든 경험을 그대로 돌려주므로, 고친 값을 POST로 보내면 사라진다.
 * 키는 만들어졌거나(saved) 만들어지지 않은 것이 확실할(rejected) 때만 버린다.
 */
const serverIds = new Map<string, string>();
const queues = new Map<string, Promise<unknown>>();
/** 만들어졌는지 아직 모르는 경험. first는 처음 보낸 내용, latest는 마지막으로 저장하려던 내용 */
const creating = new Map<string, { first: Experience; latest: Experience; key: string }>();

const serverId = (id: string) => (isNewId(id) ? (serverIds.get(id) ?? null) : id);

/** 상세 주소에 쓸 ID. 저장한 경험이면 서버 ID, 아직이면 임시 ID 그대로다 */
export const addressId = (id: string) => serverId(id) ?? id;

/** 서버 ID를 아직 모르지만 저장하려던 내용. 카드를 눌러 상세로 갈 때 빈 폼 대신 보여 준다 */
export const unconfirmed = (id: string) => creating.get(id)?.latest ?? null;

function inOrder<T>(expId: string, task: () => Promise<T>): Promise<T> {
  const run = (queues.get(expId) ?? Promise.resolve()).then(task, task);
  queues.set(expId, run.catch(() => undefined));
  return run;
}

type Result = { error?: string };

async function send(experience: Experience, key?: string) {
  const input: ExperienceInput = { ...experience, id: serverId(experience.id), stories: experience.stories.map((story) => ({ ...story, id: serverId(story.id) })) };
  const result = await saveExperienceAction(input, key);
  if (result.saved) {
    if (input.id === null) serverIds.set(experience.id, result.saved.id);
    for (const [index, id] of newStoryIds(input.stories, result.saved.stories)) serverIds.set(experience.stories[index].id, id);
  }
  return result;
}

/** 새 경험을 만든다. 앞서 만들다 결과를 모르게 된 경험이면 그때 보낸 것을 다시 보낸다 */
async function create(expId: string, { first, key }: { first: Experience; key: string }): Promise<Result> {
  const { error, saved, rejected } = await send(first, key);
  if (saved || rejected) creating.delete(expId);
  return { error };
}

/** 경험을 저장한다. 같은 경험의 앞선 저장이 끝난 뒤, 그때까지 받은 서버 ID로 보낸다 */
export function saveExperience(experience: Experience): Promise<Result> {
  return inOrder(experience.id, async () => {
    if (serverId(experience.id) === null) {
      const attempt = { first: experience, key: crypto.randomUUID() as string, ...creating.get(experience.id), latest: experience };
      creating.set(experience.id, attempt);
      const result = await create(experience.id, attempt);
      if (result.error || attempt.first === experience) return result;
    }
    const { error } = await send(experience);
    return { error };
  });
}

/** 경험을 지운다. 저장 중이면 끝난 뒤 지우고, 서버에 없는 임시 경험이면 보낼 것이 없다 */
export function removeExperience(expId: string): Promise<Result> {
  return inOrder(expId, async () => {
    // 만들어졌는지 모르면 먼저 알아낸다. 그냥 두면 화면에서만 사라지고 서버에 남는다
    const attempt = creating.get(expId);
    if (attempt) {
      const { error } = await create(expId, attempt);
      if (creating.has(expId)) return { error };
    }
    const id = serverId(expId);
    return id === null ? {} : removeExperienceAction(id);
  });
}

/** 경험마다 저장이 끝난 뒤 삭제하고, 개별 실패가 다른 경험의 삭제를 막지 않게 한다. */
export async function removeExperiences(ids: readonly string[]) {
  const removed: string[] = [];
  const errors: string[] = [];
  for (const id of new Set(ids)) {
    const result = await removeExperience(id).catch(() => ({ error: "삭제하지 못했어요. 다시 시도해 주세요." }));
    if (result.error) errors.push(result.error);
    else removed.push(id);
  }
  return { removed, errors };
}
