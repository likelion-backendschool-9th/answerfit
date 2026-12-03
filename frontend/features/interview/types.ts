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
