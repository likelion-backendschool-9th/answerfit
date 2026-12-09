package com.likelion.answerfit.user.adapter.out.persistence.entity;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 회원이 활동한 한국 날짜. 읽고 쓰기는 JDBC가 하고, 이 엔티티는 표 정의다. backend/sql/user-daily-activities-postgresql.sql */
@Entity
@Table(name = "user_daily_activities",
        uniqueConstraints = @UniqueConstraint(name = "user_daily_activities_user_day_key", columnNames = { "user_id", "activity_date" }),
        indexes = @Index(name = "user_daily_activities_day_idx", columnList = "activity_date"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserDailyActivityJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 회원은 탈퇴해도 행이 남아 외래 키 없이 둔다 */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "activity_date", nullable = false)
    private LocalDate activityDate;
}
