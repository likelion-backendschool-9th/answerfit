package com.likelion.answerfit.document.adapter.out.persistence;

import com.likelion.answerfit.document.application.port.out.DocumentAnalysisPort;
import com.likelion.answerfit.document.entity.Document;
import com.likelion.answerfit.document.entity.CompetencyKind;
import com.likelion.answerfit.document.entity.DocumentCompetency;
import com.likelion.answerfit.document.entity.DocumentGroup;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
@Transactional
public class DocumentAnalysisPersistenceAdapter implements DocumentAnalysisPort {
    private final EntityManager em;

    private boolean lock(long memberId, long groupId) {
        return em.createQuery(
                        "select g from DocumentGroup g where g.id=:id and g.userId=:owner",
                        DocumentGroup.class)
                .setParameter("id", groupId)
                .setParameter("owner", memberId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst()
                .isPresent();
    }

    public List<Input> claim(long memberId, long groupId, Instant now) {
        if (!lock(memberId, groupId)) throw new CustomException(ErrorCode.FORBIDDEN);
        var docs =
                em.createQuery(
                                "select d from Document d where d.documentGroup.id=:id and"
                                    + " d.userId=:owner order by d.id",
                                Document.class)
                        .setParameter("id", groupId)
                        .setParameter("owner", memberId)
                        .getResultList();
        if (docs.stream()
                .anyMatch(
                        d ->
                                d.getAnalysisToken() != null
                                        && d.getAnalysisStartedAt().isAfter(now.minusSeconds(180))))
            throw new CustomException(ErrorCode.INVALID_INPUT, "이미 분석 중이에요.");
        return docs.stream()
                .filter(d -> !d.analysisComplete())
                .map(
                        d -> {
                            d.beginAnalysis(UUID.randomUUID().toString(), now);
                            return new Input(
                                    d.getId(),
                                    groupId,
                                    memberId,
                                    d.getAnalysisToken(),
                                    d.getDocType().name(),
                                    d.getSourceType().name(),
                                    d.getFileKey(),
                                    d.getExtractedText(),
                                    d.getSourceUrl());
                        })
                .toList();
    }

    private Document current(Input input) {
        if (!lock(input.memberId(), input.groupId())) return null;
        var document = em.find(Document.class, input.id());
        return document != null && input.token().equals(document.getAnalysisToken())
                ? document
                : null;
    }

    public boolean start(Input input, Instant now) {
        var document = current(input);
        if (document == null) return false;
        document.beginAnalysis(input.token(), now);
        return true;
    }

    public void complete(Input input, Result result) {
        var document = current(input);
        if (document == null) return;
        em.createQuery("delete from DocumentCompetency c where c.document.id=:id")
                .setParameter("id", input.id())
                .executeUpdate();
        if (input.type().equals("JOB_DESCRIPTION")) {
            persist(document, result.competencies(), CompetencyKind.JOB_SKILL);
            persist(document, result.coreValues(), CompetencyKind.CORE_VALUE);
        }
        document.finishAnalysis(result.text());
    }

    private void persist(Document document, List<Competency> items, CompetencyKind kind) {
        int index = 0;
        for (var competency : items)
            em.persist(
                    DocumentCompetency.builder()
                            .document(document)
                            .name(competency.name())
                            .description(competency.description())
                            .evidence(competency.evidence())
                            .sortOrder(index++)
                            .kind(kind)
                            .build());
    }

    public void fail(Input input, String message) {
        var document = current(input);
        if (document != null) document.analysisFailed(message);
    }
}
