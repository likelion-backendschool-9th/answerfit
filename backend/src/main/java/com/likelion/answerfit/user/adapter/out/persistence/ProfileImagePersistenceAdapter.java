package com.likelion.answerfit.user.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.adapter.out.persistence.entity.UserProfileImageJpaEntity;
import com.likelion.answerfit.user.adapter.out.persistence.repository.UserProfileImageJpaRepository;
import com.likelion.answerfit.user.application.port.out.ProfileImagePort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class ProfileImagePersistenceAdapter implements ProfileImagePort {

    private final UserProfileImageJpaRepository repository;

    @Override
    public void save(String imageKey, String mediaType, byte[] contents) {
        repository.save(new UserProfileImageJpaEntity(imageKey, mediaType, contents));
    }

    @Override
    public void delete(String imageKey) {
        repository.deleteById(imageKey);
    }
}
