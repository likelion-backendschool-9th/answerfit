package com.likelion.answerfit.audit.application.port.in;

/**
 * 관리자 조치를 이력에 남긴다. 다른 도메인이 조치와 같은 트랜잭션 안에서 부른다. 트랜잭션 밖에서 부르면 IllegalTransactionStateException이다.
 * 그래서 조치가 실패하면 이력도 남지 않고, 이력을 남기지 못하면 조치도 되돌아간다.
 */
public interface RecordAdminAction {

    void record(Entry entry);

    /**
     * targetId는 대상의 ID(회원·질문·공지 ID, AI 제공자 이름), target은 그때의 표시 이름(닉네임, 질문 앞부분, 공지 제목)이다.
     * reason은 관리자가 쓴 사유, detail은 바뀐 값의 요약(정지 기간, 면접 한도, 예산)이다. 없으면 null이다
     */
    record Entry(long actorId, AdminAction action, String targetId, String target, String reason, String detail) {
    }
}
