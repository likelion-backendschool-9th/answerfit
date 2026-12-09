package com.likelion.answerfit.experience.adapter.out.persistence.entity;

import com.likelion.answerfit.experience.domain.model.ActivityType;
import com.likelion.answerfit.experience.domain.model.Experience;
import com.likelion.answerfit.experience.domain.model.Experience.Profile;
import com.likelion.answerfit.experience.domain.model.ExperienceDetail;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "experiences",
        indexes = @Index(name = "idx_experiences_users_id", columnList = "users_id"),
        uniqueConstraints = @UniqueConstraint(name = "uk_experiences_users_id_idempotency_key", columnNames = {"users_id", "idempotency_key"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExperienceJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // shortcut: users 표를 참조하지 않아 JPA가 만드는 스키마에는 외래 키가 없다. 운영 DDL에서 건다
    @Column(name = "users_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "activity_type", length = 20)
    private ActivityType activityType;

    @Column(name = "started_on")
    private LocalDate startedOn;

    @Column(name = "ended_on")
    private LocalDate endedOn;

    @Column(name = "organization_name", length = 100)
    private String organizationName;

    @Column(name = "my_position", length = 100)
    private String myPosition;

    /** 만들기 요청의 Idempotency-Key. 응답을 잃고 다시 보낸 요청이 경험을 또 만들지 않게 한다 */
    @Column(name = "idempotency_key", length = 64, updatable = false)
    private String idempotencyKey;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "experience", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ExperienceDetailJpaEntity> details = new ArrayList<>();

    public static ExperienceJpaEntity from(Experience experience, String idempotencyKey) {
        ExperienceJpaEntity entity = new ExperienceJpaEntity();
        entity.userId = experience.getUserId();
        entity.idempotencyKey = idempotencyKey;
        entity.apply(experience);
        return entity;
    }

    /**
     * 도메인의 값으로 바꾼다. 역량 행은 ID가 같은 행을 고치고, 없는 행은 더하고, 빠진 행은 지운다.
     * orphanRemoval이 지운 행을 알아채도록 컬렉션을 새로 끼우지 않고 같은 리스트를 고친다.
     */
    public void apply(Experience experience) {
        Profile profile = experience.getProfile();
        this.title = profile.title();
        this.activityType = profile.type();
        this.startedOn = profile.startedOn();
        this.endedOn = profile.endedOn();
        this.organizationName = profile.organization();
        this.myPosition = profile.role();

        Set<Long> kept = experience.getDetails().stream().map(ExperienceDetail::getId).collect(Collectors.toSet());
        details.removeIf(detail -> !kept.contains(detail.getId()));
        Map<Long, ExperienceDetailJpaEntity> current = details.stream().collect(Collectors.toMap(ExperienceDetailJpaEntity::getId, Function.identity()));
        for (ExperienceDetail detail : experience.getDetails()) {
            if (detail.getId() == null) {
                details.add(ExperienceDetailJpaEntity.of(this, detail));
            } else {
                current.get(detail.getId()).apply(detail);
            }
        }
    }

    public Experience toDomain() {
        Profile profile = new Profile(title, activityType, startedOn, endedOn, organizationName, myPosition);
        return Experience.restore(id, userId, profile, details.stream().map(ExperienceDetailJpaEntity::toDomain).toList());
    }

    public Long getId() {
        return id;
    }
}
