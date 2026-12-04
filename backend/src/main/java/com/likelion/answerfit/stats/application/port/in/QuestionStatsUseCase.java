package com.likelion.answerfit.stats.application.port.in;

import java.util.List;

/** 관리자 질문 통계. docs/backend/stats/README.md */
public interface QuestionStatsUseCase {

    /** 이만큼만 많이 나온 순서로 준다 */
    int LIMIT = 100;

    /** 오늘을 포함한 최근 days일(7·30·90)에 낸 메인 질문을 묶는다. 많이 나온 순서다 */
    List<Row> questions(Kind kind, int days);

    /** CS·인성은 문제은행 질문으로, 경험은 AI가 질문을 만들 때 고른 평가 단위로 묶는다 */
    enum Kind { CS, PERSONALITY, EXPERIENCE }

    /**
     * key는 CS·인성이면 문제은행 질문 id, 경험이면 평가 단위 id(U1, ITO-J01 등)다. code와 content는 경험이면 null이다.
     * evasive는 답한 것 중 사전 검사가 회피·경험 없음으로 본 수다. averageScore는 평가를 마친 것의 평균(0~100)이고 없으면 null이다
     */
    record Row(String key, String code, String content, long asked, long answered, long evasive, long scored,
            Double averageScore) {
    }
}
