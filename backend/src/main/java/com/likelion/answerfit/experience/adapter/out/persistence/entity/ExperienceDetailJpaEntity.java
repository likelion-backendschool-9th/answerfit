package com.likelion.answerfit.experience.adapter.out.persistence.entity;

import com.likelion.answerfit.experience.domain.model.ExperienceDetail;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "experience_details")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExperienceDetailJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "experiences_id", nullable = false)
    private ExperienceJpaEntity experience;

    // 운영 DB는 TEXT[]다. H2는 text[] 문법을 받지 않으므로 열 정의는 Hibernate가 DB에 맞게 고르게 둔다
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "keyword", nullable = false)
    private List<String> keywords = new ArrayList<>();

    @Column(name = "content", columnDefinition = "text")
    private String content;

    @Column(name = "performance", columnDefinition = "text")
    private String performance;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    static ExperienceDetailJpaEntity of(ExperienceJpaEntity experience, ExperienceDetail detail) {
        ExperienceDetailJpaEntity entity = new ExperienceDetailJpaEntity();
        entity.experience = experience;
        entity.apply(detail);
        return entity;
    }

    void apply(ExperienceDetail detail) {
        this.keywords = new ArrayList<>(detail.getKeywords());
        this.content = detail.getContent();
        this.performance = detail.getPerformance();
    }

    ExperienceDetail toDomain() {
        return ExperienceDetail.restore(id, keywords, content, performance);
    }

    Long getId() {
        return id;
    }
}
