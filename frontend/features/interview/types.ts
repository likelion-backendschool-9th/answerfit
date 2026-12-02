/** 백엔드 형식은 모두 미확정 */
export type InterviewMode = "practice" | "real";
/** public은 공기업, private는 사기업 */
export type CompanyType = "public" | "private";
export type InterviewType = "experience" | "cs" | "personality" | "pt";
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

export type InterviewSetup = {
  /** 고르기 전에는 null */
  company: CompanyType | null;
  mode: InterviewMode;
  type: InterviewType;
  count: number;
  groupId: string | null;
  /** 이 날짜가 지나면 영상을 지운다(YYYY-MM-DD). 고르기 전에는 null이고, 고르지 않으면 시작할 수 없다 */
  deleteAfter: string | null;
  /** 질문을 읽는 면접관 목소리와 말하는 속도 */
  voice: InterviewVoice;
  speed: SpeechSpeed;
};

export type InterviewVoice = "male" | "female";
export type SpeechSpeed = "slow" | "normal" | "fast";

export type Question = { id: string; category: string; text: string; hint: string };
export type Interview = { id: string; mode: InterviewMode; type: InterviewType; questions: Question[] };

export type AnswerInput = { interviewId: string; questionId: string; seconds: number };
export type AnswerResult = { ok: true; followUp: Question | null } | { ok: false; error: string };
