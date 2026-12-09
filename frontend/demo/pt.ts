import "server-only";
import { MAX_MEMO_LENGTH, PRESENTATION_SECONDS } from "@/features/interview/pt";
import type { PtArticle, PtState } from "@/features/interview/types";
import { readStore, writeStore } from "./store";

/** 실제 서버와 같은 문장이다(InterviewPt.PRESENTATION_TEXT). 공기업도 같다 */
export const DEMO_PRESENTATION_TEXT = "고른 기사의 이슈를 설명하고, 이에 대한 자신의 견해를 근거와 함께 발표해 주세요.";
const PREPARATION_MS = 20 * 60_000;

/** 시연용으로 지어낸 기사다. 원문 링크는 열리지 않는 예시 주소다 */
const ARTICLES: Omit<PtArticle, "publishedAt">[] = [
  {
    id: "a1",
    title: "생성형 AI 고객센터 도입 늘자 답변 품질 검증이 과제로",
    summary: "기업들이 상담 챗봇에 생성형 AI를 붙이면서 응답 속도는 빨라졌지만, 틀린 안내를 걸러 낼 검증 체계를 갖춘 곳은 아직 적다.",
    press: "예시경제",
    url: "https://example.com/news/ai-contact-center",
  },
  {
    id: "a2",
    title: "클라우드 비용 급증에 캐시·예약 인스턴스로 절감 나선 스타트업들",
    summary: "트래픽이 늘며 클라우드 비용이 매출보다 빠르게 오르자, 스타트업들이 캐시 계층과 예약 인스턴스로 월 비용을 30%가량 줄이고 있다.",
    press: "예시테크",
    url: "https://example.com/news/cloud-cost",
  },
  {
    id: "a3",
    title: "패스키 지원 서비스 1년 새 두 배로… 비밀번호 없는 로그인 확산",
    summary: "피싱 피해가 이어지면서 패스키를 지원하는 국내 서비스가 늘었다. 다만 기기를 잃어버렸을 때의 복구 절차가 새 과제로 꼽힌다.",
    press: "예시데일리",
    url: "https://example.com/news/passkey",
  },
];

type Saved = {
  shownAt: number;
  selected: string | null;
  memo: string | null;
  presentationEndsAt: number | null;
  presented: boolean;
};
const key = (id: string) => `pt:${id}`;

const fresh = (): Saved => ({ shownAt: Date.now(), selected: null, memo: null, presentationEndsAt: null, presented: false });

/** 화면을 그리는 중에는 쿠키를 쓸 수 없어 면접을 만들 때 저장해 둔다. 서버를 다시 켜 기록이 없으면 지금부터 센다 */
const read = async (id: string) => (await readStore<Saved | null>(key(id), null)) ?? fresh();

/** 후보를 처음 보여 준 시각부터 준비 시간을 센다. 공기업도 사기업처럼 기사 견해 발표다 */
export async function createDemoPt(id: string) {
  await writeStore(key(id), fresh());
}

const candidates = (published: string): PtArticle[] => ARTICLES.map((article) => ({ ...article, publishedAt: published }));

const iso = (time: number | null) => (time === null ? null : new Date(time).toISOString());

function view(saved: Saved): PtState {
  const published = new Date(saved.shownAt - 86_400_000).toISOString();
  return {
    phase: saved.presented ? "qna" : saved.presentationEndsAt ? "presenting" : "preparing",
    articles: candidates(published),
    selectedArticleId: saved.selected,
    memo: saved.memo,
    prepEndsAt: new Date(saved.shownAt + PREPARATION_MS).toISOString(),
    presentationEndsAt: iso(saved.presentationEndsAt),
    serverTime: new Date().toISOString(),
  };
}

export async function findDemoPt(id: string) {
  return view(await read(id));
}

const start = (saved: Saved, now: number): Saved =>
  saved.presentationEndsAt || !saved.selected ? saved : { ...saved, presentationEndsAt: now + PRESENTATION_SECONDS * 1000 };

/** 실제 서버처럼, 준비 시간이 지난 뒤에 고르면 바로 발표를 시작한다 */
export async function selectDemoArticle(id: string, articleId: string) {
  const saved = await read(id);
  if (saved.selected || !candidates("").some((article) => article.id === articleId)) return;
  const now = Date.now();
  const selected = { ...saved, selected: articleId };
  await writeStore(key(id), now >= saved.shownAt + PREPARATION_MS ? start(selected, now) : selected);
}

export async function saveDemoMemo(id: string, memo: string) {
  const saved = await read(id);
  if (!saved.presented) await writeStore(key(id), { ...saved, memo: memo.slice(0, MAX_MEMO_LENGTH) });
}

export async function startDemoPresentation(id: string) {
  const saved = await read(id);
  const started = start(saved, Date.now());
  await writeStore(key(id), started);
  return view(started);
}

/** 발표를 마치면 질의응답 질문이 붙는다 */
export async function finishDemoPresentation(id: string) {
  const saved = await read(id);
  if (saved.presentationEndsAt) await writeStore(key(id), { ...saved, presented: true });
}

export async function isDemoPresented(id: string) {
  return (await readStore<Saved | null>(key(id), null))?.presented ?? false;
}
