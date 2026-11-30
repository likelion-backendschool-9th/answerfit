package com.likelion.answerfit.user.adapter.out.persistence.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.likelion.answerfit.user.adapter.out.persistence.entity.UserProfileImageJpaEntity;

public interface UserProfileImageJpaRepository extends JpaRepository<UserProfileImageJpaEntity, String> {
}
