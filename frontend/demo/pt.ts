import "server-only";
import { MAX_MEMO_LENGTH, PRESENTATION_SECONDS } from "@/features/interview/pt";
import type { PtArticle, PtState } from "@/features/interview/types";
import { readStore, writeStore } from "./store";

/** 실제 서버와 같은 문장이다(InterviewPt.PRESENTATION_TEXT, PUBLIC_PRESENTATION_TEXT) */
export const DEMO_PRESENTATION_TEXT = "고른 기사의 기술이나 사건을 분석하고, 우리 서비스에 어떻게 적용하거나 대비할지 발표해 주세요.";
export const DEMO_PUBLIC_PRESENTATION_TEXT = "고른 과제의 지시문과 배경자료를 바탕으로 발표해 주세요.";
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

/** 시연용 공기업 과제. 실제 과제(AI 서버 pt_tasks.json)를 줄여 쓴 예시라 지시문과 배경자료가 짧다 */
const TASKS: PtArticle[] = [
  {
    id: "t1",
    taskId: "PT-ITO-03",
    title: "CDC(Change Data Capture) 기술 검토 및 적용 판단",
    summary: "운영 DB의 변경분을 분석 시스템으로 옮기는 방식으로 CDC를 검토하고, 우리 기관에 적용할지 판단해 발표하세요.",
    press: "정보기술운영",
    url: null,
    publishedAt: null,
    background: "야간 일괄 이관으로 분석 데이터가 하루씩 늦어지고 있습니다.\n운영 DB 부하를 늘리지 않는 방법이 필요합니다.",
    artifact: "none",
  },
  {
    id: "t2",
    taskId: "PT-ITD-04",
    title: "Stack과 Queue의 차이 및 C언어 Stack 함수 구현",
    summary: "Stack과 Queue의 차이를 설명하고, C언어로 push·pop 함수를 구현해 발표하세요.",
    press: "정보기술개발",
    url: null,
    publishedAt: null,
    background: "배열 기반 Stack을 쓰는 레거시 모듈을 점검하고 있습니다.",
    artifact: "code",
  },
  {
    id: "t3",
    taskId: "PT-ITD-03",
    title: "카메라 원격제어 서버·클라이언트 프로그램 구현 설계",
    summary: "원격지 카메라를 제어하는 서버·클라이언트 구조를 설계하고 통신 방식을 설명하세요.",
    press: "정보기술개발",
    url: null,
    publishedAt: null,
    background: "현장 카메라 10대를 관제실에서 원격으로 돌리고 확대해야 합니다.",
    artifact: "diagram",
  },
];

type Saved = {
  shownAt: number;
  selected: string | null;
  memo: string | null;
  presentationEndsAt: number | null;
  presented: boolean;
  /** 공기업이면 기사 대신 NCS 발표과제를 보여 준다 */
  tasks?: boolean;
};
const key = (id: string) => `pt:${id}`;

const fresh = (): Saved => ({ shownAt: Date.now(), selected: null, memo: null, presentationEndsAt: null, presented: false });

/** 화면을 그리는 중에는 쿠키를 쓸 수 없어 면접을 만들 때 저장해 둔다. 서버를 다시 켜 기록이 없으면 지금부터 센다 */
const read = async (id: string) => (await readStore<Saved | null>(key(id), null)) ?? fresh();

/** 후보를 처음 보여 준 시각부터 준비 시간을 센다 */
export async function createDemoPt(id: string, company: "public" | "private" | null) {
  await writeStore(key(id), { ...fresh(), tasks: company === "public" });
}

const candidates = (saved: Saved, published: string): PtArticle[] =>
  saved.tasks ? TASKS : ARTICLES.map((article) => ({ ...article, publishedAt: published }));

const iso = (time: number | null) => (time === null ? null : new Date(time).toISOString());

function view(saved: Saved): PtState {
  const published = new Date(saved.shownAt - 86_400_000).toISOString();
  return {
    phase: saved.presented ? "qna" : saved.presentationEndsAt ? "presenting" : "preparing",
    articles: candidates(saved, published),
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
  if (saved.selected || !candidates(saved, "").some((article) => article.id === articleId)) return;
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
