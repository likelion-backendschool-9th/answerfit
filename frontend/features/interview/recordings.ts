/** 로컬 재생을 유지하고, 면접 종료 전에 서버 저장을 확인한다. */
const recordings = new Map<string, Blob>();
/** 답변하는 동안 따로 녹음한 WAV. 서버가 글자로 바꾸는 데만 쓴다(#137) */
const audios = new Map<string, Blob>();
const urls = new Map<string, string>();
const uploading = new Map<string, Promise<void>>();
const uploaded = new Set<string>();
const capturing = new Map<string, Promise<void>>();
const complete = new Map<string, () => void>();
const failures = new Set<string>();
const key = (interviewId: string, questionId: string) => `${interviewId}/${questionId}`;

export function saveAnswerAudio(interviewId: string, questionId: string, audio: Blob) {
  audios.set(key(interviewId, questionId), audio);
}

/** 답변 음성을 올린다. 올린 뒤에는 브라우저에서 지운다 */
async function uploadAnswerAudio(interviewId: string, questionId: string) {
  const name = key(interviewId, questionId);
  const audio = audios.get(name);
  if (!audio) return;
  const body = new FormData();
  body.append("audio", audio, "answer.wav");
  const response = await fetch(`/api/interviews/${encodeURIComponent(interviewId)}/questions/${encodeURIComponent(questionId)}/audio`, { method: "PUT", body });
  if (!response.ok) {
    const result = await response.json().catch(() => null);
    throw new Error(result?.error?.detail ?? "답변 음성을 저장하지 못했어요. 다시 시도해 주세요.");
  }
  audios.delete(name);
}

export function saveRecording(interviewId: string, questionId: string, recording: Blob) {
  forget(key(interviewId, questionId));
  const name = key(interviewId, questionId);
  recordings.set(name, recording);
  complete.get(name)?.();
  capturing.delete(name); complete.delete(name); failures.delete(name);
}

/** 재생과 내려받기에 쓰는 주소. 녹화가 없으면 null. 같은 녹화에는 같은 주소를 준다 */
export function recordingUrl(interviewId: string, questionId: string, serverAvailable = false) {
  const name = key(interviewId, questionId);
  const recording = recordings.get(name);
  if (!recording) return serverAvailable ? `/api/interviews/${encodeURIComponent(interviewId)}/questions/${encodeURIComponent(questionId)}/video` : null;
  const url = urls.get(name) ?? URL.createObjectURL(recording);
  urls.set(name, url);
  return url;
}

function forget(name: string) {
  const url = urls.get(name);
  if (url) URL.revokeObjectURL(url);
  urls.delete(name);
  recordings.delete(name);
  uploaded.delete(name);
}

export async function discardRecordings(interviewId: string) {
  await Promise.allSettled([...uploading.entries()].filter(([name]) => name.startsWith(`${interviewId}/`)).map(([, promise]) => promise));
  const response = await fetch(`/api/interviews/${encodeURIComponent(interviewId)}/videos`, { method: "DELETE" });
  if (!response.ok) throw new Error("면접 영상을 정리하지 못했어요. 다시 시도해 주세요.");
  for (const name of new Set([...recordings.keys(), ...capturing.keys()])) if (name.startsWith(`${interviewId}/`)) {
    forget(name); audios.delete(name); complete.get(name)?.(); capturing.delete(name); complete.delete(name); failures.delete(name);
  }
}

export function beginRecording(interviewId: string, questionId: string) {
  const name = key(interviewId, questionId);
  capturing.set(name, new Promise<void>(resolve => complete.set(name, resolve)));
}

export function failRecording(interviewId: string, questionId: string) {
  const name = key(interviewId, questionId);
  failures.add(name); complete.get(name)?.(); capturing.delete(name); complete.delete(name);
}

export function uploadRecording(interviewId: string, questionId: string): Promise<void> {
  const name = key(interviewId, questionId);
  const existing = uploading.get(name);
  if (existing) return existing;
  if (uploaded.has(name)) return Promise.resolve();
  const blob = recordings.get(name);
  if (!blob) return Promise.resolve();
  const task = (async () => {
    const body = new FormData();
    body.append("video", blob, blob.type.startsWith("video/mp4") ? "answer.mp4" : "answer.webm");
    const response = await fetch(`/api/interviews/${encodeURIComponent(interviewId)}/questions/${encodeURIComponent(questionId)}/video`, { method: "PUT", body });
    if (!response.ok) {
      const result = await response.json().catch(() => null);
      throw new Error(result?.error?.detail ?? "영상을 저장하지 못했어요. 다시 시도해 주세요.");
    }
    uploaded.add(name);
  })().finally(() => uploading.delete(name));
  uploading.set(name, task);
  return task;
}

/** 문항 녹화가 끝나 서버에 올라갈 때까지 기다린다. 서버가 저장된 녹화로 답변을 글자로 바꾼다 */
export async function uploadAnswerRecording(interviewId: string, questionId: string) {
  await capturing.get(key(interviewId, questionId));
  // 일시적인 실패는 한 번 더 올린다. 녹음 없이 답을 보내면 글자 없는 답으로 남으므로 그래도 실패하면 알린다
  await uploadAnswerAudio(interviewId, questionId).catch(() => uploadAnswerAudio(interviewId, questionId));
  await uploadRecording(interviewId, questionId).catch(() => uploadRecording(interviewId, questionId));
}

export async function uploadRecordings(interviewId: string) {
  const prefix = `${interviewId}/`;
  await Promise.all([...capturing.entries()].filter(([name]) => name.startsWith(prefix)).map(([, promise]) => promise));
  if ([...failures].some(name => name.startsWith(prefix))) throw new Error("녹화에 실패한 문항이 있어요. 이 면접의 영상을 모두 저장할 수 없어요.");
  for (const name of recordings.keys()) if (name.startsWith(prefix)) await uploadRecording(interviewId, name.slice(prefix.length));
}
