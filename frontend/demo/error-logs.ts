import "server-only";
import type { ErrorLog } from "@/features/admin/types";
import { demoTime } from "./clock";

const AT = "\tat ";

/** 시연용 오류 로그. 실제 로그가 아니다 */
const LOGS: ErrorLog[] = [
  { id: "9", at: demoTime("2026-11-25", "16:40"), source: "AI", level: "WARN", logger: "app.clients.azure_speech", message: "azure_speech_error kind=STT_FAILED status=401 azureCode=-", exception: null },
  { id: "8", at: demoTime("2026-11-25", "16:40"), source: "BACKEND", level: "WARN", logger: "com.likelion.answerfit.interview.adapter.out.ai.HttpInterviewAi", message: "답변 음성 STT 실패: status=422, code=STT_REJECTED, retryable=false", exception: null },
  {
    id: "7", at: demoTime("2026-11-25", "14:12"), source: "BACKEND", level: "ERROR", logger: "com.likelion.answerfit.global.exception.GlobalExceptionHandler", message: "처리하지 못한 오류",
    exception: `org.springframework.dao.DataIntegrityViolationException\n${AT}com.likelion.answerfit.interview.adapter.out.persistence.InterviewProgressPersistence.recordAnswer(InterviewProgressPersistence.java:372)\n${AT}com.likelion.answerfit.interview.application.service.InterviewProgressService.answer(InterviewProgressService.java:154)\nCaused by: org.postgresql.util.PSQLException\n${AT}org.postgresql.core.v3.QueryExecutorImpl.receiveErrorResponse(QueryExecutorImpl.java:2733)\n`,
  },
  { id: "6", at: demoTime("2026-11-25", "11:03"), source: "AI", level: "ERROR", logger: "app.core.errors", message: "unhandled_error path=/internal/v1/experience/thread-evaluations type=KeyError", exception: "builtins.KeyError\n  File \"/app/app/services/experience/thread_evaluator.py\", line 88, in evaluate\n    unit = units[unit_id]\n" },
  { id: "5", at: demoTime("2026-11-24", "21:47"), source: "BACKEND", level: "WARN", logger: "com.likelion.answerfit.aitoken.adapter.in.scheduling.AiQuotaAlertWorker", message: "AI 제공자 크레딧·한도 소진을 관리자에게 알림: 1건", exception: null },
  { id: "4", at: demoTime("2026-11-24", "21:46"), source: "AI", level: "WARN", logger: "app.services.llm_runner", message: "llm_quota_exhausted provider=anthropic task=turn_check", exception: null },
  { id: "3", at: demoTime("2026-11-23", "09:15"), source: "AI", level: "WARN", logger: "app.services.speech.stt_service", message: "stt_timeout requestId=0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11 bytes=3842044 timeoutSec=10", exception: null },
  { id: "2", at: demoTime("2026-11-22", "18:30"), source: "BACKEND", level: "ERROR", logger: "com.likelion.answerfit.evaluation.adapter.in.scheduling.AnswerEvaluationWorker", message: "답변 평가 작업 실패", exception: `java.lang.IllegalStateException\n${AT}com.likelion.answerfit.evaluation.application.service.AnswerEvaluationService.evaluate(AnswerEvaluationService.java:88)\n` },
];

export const listDemoErrorLogs = async () => LOGS;
