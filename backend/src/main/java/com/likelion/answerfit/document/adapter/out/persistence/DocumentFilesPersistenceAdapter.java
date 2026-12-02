package com.likelion.answerfit.document.adapter.out.persistence;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import com.likelion.answerfit.document.application.port.out.DocumentFilesPort;
import com.likelion.answerfit.document.entity.*;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import lombok.RequiredArgsConstructor;
@Repository
@RequiredArgsConstructor
public class DocumentFilesPersistenceAdapter implements DocumentFilesPort {
    private final EntityManager em;
    public long createGroup(long memberId, String name, LocalDate date) {
        var group = DocumentGroup.builder().userId(memberId).name(name).interviewDate(date).build();
        em.persist(group); em.flush(); return group.getId();
    }
    public void add(long memberId, long groupId, String type, String title, Source source) {
        var group = em.getReference(DocumentGroup.class, groupId);
        var kind = DocType.valueOf(type);
        var document = switch (source.type()) {
            case "FILE" -> Document.createFromFile(memberId, group, kind, title, source.key(), source.filename());
            case "URL" -> Document.createFromUrl(memberId, group, kind, title, source.url());
            default -> Document.createFromText(memberId, group, kind, title, source.text());
        };
        em.persist(document);
    }
    public Optional<Source> find(long memberId, long id) {
        return em.createQuery("select d from Document d join d.documentGroup g where d.id = :id and d.userId = :member and g.userId = :member", Document.class)
            .setParameter("id", id).setParameter("member", memberId).getResultStream().findFirst()
            .map(d -> new Source(d.getSourceType().name(), d.getTitle(), d.getFileKey(), d.getOriginalFilename(), d.getExtractedText(), d.getSourceUrl()));
    }
    public List<Deleted> deletedFiles() {
        List<Object[]> rows = em.createNativeQuery("select id, file_key from documents where deleted_at is not null and file_key is not null order by id", Object[].class)
            .setMaxResults(100).getResultList();
        return rows.stream().map(row -> new Deleted(((Number)row[0]).longValue(), (String)row[1])).toList();
    }
    public void fileDeleted(long id, String key) {
        em.createNativeQuery("update documents set file_key = null where id = :id and file_key = :key and deleted_at is not null")
            .setParameter("id", id).setParameter("key", key).executeUpdate();
    }
}
