/** 백엔드 형식은 모두 미확정 */
export type InterviewMode = "practice" | "real";
/** public은 공기업, private는 사기업 */
export type CompanyType = "public" | "private";
export type InterviewType = "experience" | "cs" | "personality" | "pt";
/** 질문을 읽는 면접관 목소리와 속도 */
export type SpeechVoice = "male" | "female";
export type SpeechSpeed = "slow" | "normal" | "fast";
/** 기록에 남는 유형 */
export type RecordType = InterviewType;

export type DocumentGroup = {
  id: string;
  name: string;
  /** 요약에 쓰는 짧은 이름 */
  shortName: string;
  description: string;
  /** 기업 면접일(YYYY-MM-DD). 없으면 null */
  interviewDate: string | null;
  /** 스캔에 실패한 그룹은 고를 수 없다 */
  error: string | null;
  analyzing?: boolean;
  analysisStartedAt?: string | null;
  /** 등록한 날(YYYY-MM-DD) */
  createdOn: string;
  files: DocumentFile[];
};

export type DocumentFile = { id: string; name: string; kind: "pdf" | "link" | "text"; uploadedAt: string };

/** 묶은 면접의 한 유형. count는 그 유형의 메인 질문 수(3~8) */
export type InterviewSection = { type: InterviewType; count: number };

export type InterviewSetup = {
  /** 고르기 전에는 null */
  company: CompanyType | null;
  mode: InterviewMode;
  /** 진행 순서대로. 실전 모드에서만 3개까지 묶는다 */
  sections: InterviewSection[];
  groupId: string | null;
  /** 이 날짜가 지나면 영상을 지운다(YYYY-MM-DD). 비우면 30일 뒤 */
  deleteAfter: string | null;
  /** 인성 면접에서 직접 입력한 회사 핵심가치. 다른 유형은 빈 배열 */
  coreValues: string[];
  voice: SpeechVoice;
  speed: SpeechSpeed;
};

/** type은 질문이 속한 섹션의 유형. 없으면 면접의 type이다 */
export type Question = { id: string; type?: InterviewType; category: string; text: string; hint: string };
/** type은 첫 섹션의 유형이다 */
export type Interview = { id: string; mode: InterviewMode; type: InterviewType; sections?: InterviewSection[]; questions: Question[] };

/** gazeScore는 브라우저에서 잰 정면 응시 점수(0~100)이고, 재지 못했으면 null이다(#92) */
export type AnswerInput = { interviewId: string; questionId: string; seconds: number; gazeScore: number | null };
export type AnswerResult = { ok: true; followUp: Question | null } | { ok: false; error: string };

/** PT 단계. 질의응답이 끝난 뒤는 면접 상태(분석 중·완료)로 본다 */
export type PtPhase = "preparing" | "presenting" | "qna";
/** 메모에 꼭 적어야 하는 산출물. none이면 없다 */
export type PtArtifact = "none" | "code" | "diagram";
/**
 * 과제 후보. 사기업은 기사로, 원문은 언론사 링크(url)로만 연다. publishedAt은 ISO 시각이다.
 * 공기업은 NCS 발표과제로, taskId가 있고 summary는 지시문, press는 직무, background는 배경자료다. url·publishedAt은 없다.
 */
export type PtArticle = {
  id: string;
  title: string;
  summary: string;
  press: string;
  url: string | null;
  publishedAt: string | null;
  taskId?: string | null;
  background?: string | null;
  artifact?: PtArtifact | null;
};
/** 시각은 모두 서버 기준 ISO 시각이다. 화면은 serverTime과의 차이로 남은 시간을 그린다 */
export type PtState = {
  phase: PtPhase;
  articles: PtArticle[];
  selectedArticleId: string | null;
  memo: string | null;
  prepEndsAt: string;
  presentationEndsAt: string | null;
  serverTime: string;
};
