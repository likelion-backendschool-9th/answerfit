package com.likelion.answerfit.document.adapter.out.persistence;

import com.likelion.answerfit.document.application.port.out.DocumentGroupPort;
import com.likelion.answerfit.document.domain.model.DocumentGroupView;
import com.likelion.answerfit.document.entity.Document;
import com.likelion.answerfit.document.entity.DocumentGroup;
import com.likelion.answerfit.document.entity.ExtractStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Repository;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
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
                            String error =
                                    docs.stream()
                                                    .anyMatch(
                                                            d ->
                                                                    d.getExtractStatus()
                                                                            == ExtractStatus.FAILED)
                                            ? "서류 처리에 실패했어요."
                                            : docs.stream()
                                                            .anyMatch(
                                                                    d ->
                                                                            d.getExtractStatus()
                                                                                    == ExtractStatus
                                                                                            .PENDING)
                                                    ? "원본은 저장됐어요. 문서 분석 연동이 필요해요."
                                                    : null;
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
                                    files);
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
