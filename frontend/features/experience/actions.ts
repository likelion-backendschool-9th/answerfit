"use server";

import { ApiError, ApiNotConnectedError } from "@/lib/backend-http";
import { removeExperience, saveExperience, searchExperiences } from "./api";
import { experienceError, toExperience } from "./rules";
import type { Experience, ExperienceHits } from "./types";

type Result = { error?: string };

function messageOf(error: unknown) {
  if (error instanceof ApiNotConnectedError) return "아직 연동되지 않은 API예요.";
  if (error instanceof ApiError) return error.message;
  throw error;
}

const KEY = /^[\w-]{1,64}$/;

/**
 * id가 null이면 새로 만든다. 성공하면 서버 ID가 붙은 경험을 돌려준다. 같은 key로 다시 만들면 먼저 만든 경험을 돌려준다.
 * rejected면 내용이 틀려(400) 같은 내용으로는 저장된 적이 없는 것이 확실하다.
 * 그 밖의 오류는 저장됐는지 알 수 없다. 401 같은 거절도 그 요청만 막혔을 뿐, 앞서 응답을 잃은 같은 요청은 저장됐을 수 있다
 */
export async function saveExperienceAction(input: unknown, key?: unknown): Promise<Result & { saved?: Experience; rejected?: boolean }> {
  const experience = toExperience(input);
  if (!experience || (key !== undefined && !(typeof key === "string" && KEY.test(key)))) return { error: "저장할 수 없는 값이에요.", rejected: true };
  const problem = experienceError(experience);
  if (problem) return { error: problem, rejected: true };
  try {
    return { saved: await saveExperience(experience, key) };
  } catch (error) {
    return { error: messageOf(error), rejected: error instanceof ApiError && error.status === 400 };
  }
}

/** 붙여 넣은 행을 새 경험으로 저장하고, 서버 ID가 붙은 경험을 돌려준다. 하나라도 틀리면 아무것도 저장하지 않는다 */
export async function importExperiencesAction(inputs: unknown): Promise<Result & { saved?: Experience[] }> {
  if (!Array.isArray(inputs) || inputs.length === 0 || inputs.length > 200) return { error: "가져올 행이 없거나 너무 많아요. 200행까지 가져올 수 있어요." };
  const items = inputs.map(toExperience);
  if (items.some((item) => !item || experienceError(item))) return { error: "가져올 수 없는 행이 있어요." };
  const saved: Experience[] = [];
  try {
    // shortcut: 한 행씩 저장해 중간에 실패하면 앞 행만 남는다. 백엔드에 일괄 저장 API가 생기면 바꾼다
    for (const item of items) saved.push(await saveExperience({ ...item!, id: null, stories: item!.stories.map((story) => ({ ...story, id: null })) }));
  } catch (error) {
    return { error: messageOf(error) };
  }
  return { saved };
}

/** 검색어는 SearchField와 같은 100자까지 */
export async function searchExperiencesAction(query: unknown): Promise<Result & { hits?: ExperienceHits }> {
  if (typeof query !== "string" || query.length > 100) return { error: "검색어는 100자 이내로 입력해 주세요." };
  try {
    return { hits: await searchExperiences(query) };
  } catch (error) {
    return { error: messageOf(error) };
  }
}

export async function removeExperienceAction(id: unknown): Promise<Result> {
  if (typeof id !== "string" || !id) return { error: "지울 경험을 찾지 못했어요." };
  try {
    await removeExperience(id);
  } catch (error) {
    return { error: messageOf(error) };
  }
  return {};
}
