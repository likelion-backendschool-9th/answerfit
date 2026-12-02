package com.likelion.answerfit.document.adapter.out.persistence;

import com.likelion.answerfit.document.application.port.out.DocumentGroupPort;
import com.likelion.answerfit.document.domain.model.DocumentGroupView;
import com.likelion.answerfit.document.entity.Document;
import com.likelion.answerfit.document.entity.DocumentGroup;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class DocumentGroupPersistenceAdapter implements DocumentGroupPort {
    private final EntityManager em;

    public List<DocumentGroupView> list(long memberId) {
        var groups =
                em.createQuery(
                                "select g from DocumentGroup g where g.userId = :member order by"
                                    + " g.createdAt desc, g.id desc",
                                DocumentGroup.class)
                        .setParameter("member", memberId)
                        .getResultList();
        if (groups.isEmpty()) return List.of();
        Map<Long, List<Document>> documents =
                em
                        .createQuery(
                                """
select d from Document d join fetch d.documentGroup g where d.userId = :member and g.userId = :member
order by d.createdAt, d.id
""",
                                Document.class)
                        .setParameter("member", memberId)
                        .getResultList()
                        .stream()
                        .collect(Collectors.groupingBy(d -> d.getDocumentGroup().getId()));
        return groups.stream()
                .map(
                        g -> {
                            var docs = documents.getOrDefault(g.getId(), List.of());
                            var analysisStartedAt =
                                    docs.stream()
                                            .filter(d -> d.getAnalysisToken() != null)
                                            .map(Document::getAnalysisStartedAt)
                                            .filter(Objects::nonNull)
                                            .max(Instant::compareTo)
                                            .orElse(null);
                            boolean analyzing =
                                    analysisStartedAt != null
                                            && analysisStartedAt.isAfter(
                                                    Instant.now().minusSeconds(180));
                            String error =
                                    analyzing
                                            ? "서류를 분석하고 있어요."
                                            : docs.stream()
                                                    .filter(d -> d.getAnalysisError() != null)
                                                    .map(Document::getAnalysisError)
                                                    .findFirst()
                                                    .orElse(null);
                            if (error == null && docs.stream().anyMatch(d -> !d.analysisComplete()))
                                error = "서류 본문·역량 분석이 필요해요. 서류 관리에서 분석해 주세요.";
                            var files =
                                    docs.stream()
                                            .map(
                                                    d ->
                                                            new DocumentGroupView.File(
                                                                    d.getId().toString(),
                                                                    d.getTitle(),
                                                                    switch (d.getSourceType()) {
                                                                        case FILE -> "pdf";
                                                                        case URL -> "link";
                                                                        case TEXT -> "text";
                                                                    },
                                                                    d.getCreatedAt()))
                                            .toList();
                            return new DocumentGroupView(
                                    g.getId().toString(),
                                    g.getName(),
                                    g.getName(),
                                    "서류 " + docs.size() + "개",
                                    g.getInterviewDate() == null
                                            ? null
                                            : g.getInterviewDate().toString(),
                                    error,
                                    g.getCreatedAt()
                                            .atZone(ZoneId.of("Asia/Seoul"))
                                            .toLocalDate()
                                            .toString(),
                                    files,
                                    analyzing,
                                    analysisStartedAt);
                        })
                .toList();
    }

    private Optional<DocumentGroup> owned(long memberId, long id) {
        return em.createQuery(
                        "select g from DocumentGroup g where g.id = :id and g.userId = :member",
                        DocumentGroup.class)
                .setParameter("id", id)
                .setParameter("member", memberId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultStream()
                .findFirst();
    }

    public boolean rename(long memberId, long id, String name) {
        var group = owned(memberId, id);
        group.ifPresent(g -> g.rename(name));
        return group.isPresent();
    }

    public boolean delete(long memberId, long id) {
        var group = owned(memberId, id);
        if (group.isEmpty()) return false;
        em.createQuery(
                        "select d from Document d where d.documentGroup.id = :id and d.userId ="
                            + " :member",
                        Document.class)
                .setParameter("id", id)
                .setParameter("member", memberId)
                .getResultList()
                .forEach(Document::delete);
        group.get().delete();
        return true;
    }
}
