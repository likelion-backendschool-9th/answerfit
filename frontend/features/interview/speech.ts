import type { InterviewVoice, SpeechSpeed } from "./types";

/** 한국어를 읽는 데 걸리는 시간 어림값 */
const MS_PER_CHARACTER = 130;
const MIN_MS = 3000;
/** 서버 음성이 이 시간 안에 재생을 시작하지 않으면 브라우저 음성으로 넘어간다 */
export const SERVER_SPEECH_WAIT_MS = 4000;

/** 면접 질문을 읽은 서버 음성 주소 */
export const questionSpeechUrl = (interviewId: string, questionId: string) =>
  `/api/interviews/${encodeURIComponent(interviewId)}/questions/${encodeURIComponent(questionId)}/speech`;

/** 면접 준비 화면에서 고른 목소리·속도로 미리 듣는 서버 음성 주소. 문장은 백엔드와 같다 */
export const sampleSpeechUrl = (voice: InterviewVoice, speed: SpeechSpeed) =>
  `/api/interviews/speech-sample?voice=${encodeURIComponent(voice)}&speed=${encodeURIComponent(speed)}`;

/**
 * 서버 음성(audioUrl)을 재생하고, 다 읽으면 onEnd를 한 번 부른다. 멈추는 함수를 돌려준다.
 * 서버 음성이 없거나 재생하지 못하면 브라우저 내장 음성으로 대신 읽는다.
 */
export function speak(text: string, onEnd: () => void, audioUrl?: string) {
  if (!audioUrl || typeof Audio === "undefined") return speakWithBrowser(text, onEnd);
  const audio = new Audio(audioUrl);
  let done = false;
  let stopBrowser: (() => void) | undefined;
  const fallback = () => {
    if (done) return;
    done = true;
    clearTimeout(waiting);
    audio.pause();
    stopBrowser = speakWithBrowser(text, onEnd);
  };
  // 음성 생성이 늦거나 연결이 멈춰 onerror가 오지 않아도 오래 침묵하지 않는다
  const waiting = setTimeout(fallback, SERVER_SPEECH_WAIT_MS);
  audio.onplaying = () => clearTimeout(waiting);
  audio.onended = () => {
    if (done) return;
    done = true;
    onEnd();
  };
  audio.onerror = fallback;
  // 자동 재생이 막혀도 브라우저 음성으로 넘어간다
  audio.play().catch(fallback);
  return () => {
    done = true;
    clearTimeout(waiting);
    audio.pause();
    stopBrowser?.();
  };
}

/**
 * 브라우저 내장 음성으로 읽고, 다 읽으면 onEnd를 한 번 부른다. 멈추는 함수를 돌려준다.
 * 음성을 쓸 수 없으면 읽는 시간만큼 기다린 뒤 onEnd를 부른다.
 */
function speakWithBrowser(text: string, onEnd: () => void) {
  const synth = typeof window === "undefined" ? undefined : window.speechSynthesis;
  const readingMs = Math.max(MIN_MS, text.length * MS_PER_CHARACTER);
  let done = false;
  const finish = () => {
    if (done) return;
    done = true;
    clearTimeout(timer);
    onEnd();
  };
  // 브라우저가 끝났다고 알려 주지 않는 경우에도 넘어간다
  let timer = setTimeout(finish, synth ? readingMs * 3 : readingMs);

  if (synth) {
    const startedAt = Date.now();
    const waitRest = () => {
      if (done) return;
      clearTimeout(timer);
      timer = setTimeout(finish, Math.max(0, readingMs - (Date.now() - startedAt)));
    };
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.lang = "ko-KR";
    // 음성이 없는 브라우저는 시작하자마자 끝났다고 알린다
    utterance.onend = () => (Date.now() - startedAt < 500 ? waitRest() : finish());
    utterance.onerror = waitRest;
    synth.cancel();
    synth.speak(utterance);
  }

  return () => {
    done = true;
    clearTimeout(timer);
    synth?.cancel();
  };
}
