package com.likelion.answerfit.aitoken.adapter.out.persistence;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.aitoken.application.port.out.ActiveProviderPort;

@Component
class AiActiveProviderAdapter implements ActiveProviderPort {

    private final AiActiveProviderRepository repository;

    AiActiveProviderAdapter(AiActiveProviderRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public String activeProvider() {
        return repository.findById(AiActiveProviderJpaEntity.ID).map(AiActiveProviderJpaEntity::getProvider).orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public Selection selection() {
        return repository.findById(AiActiveProviderJpaEntity.ID)
                .map(row -> new Selection(row.getProvider(), row.getVersion())).orElse(new Selection(null, 0));
    }

    @Override
    @Transactional
    public void save(String provider) {
        repository.findById(AiActiveProviderJpaEntity.ID).ifPresentOrElse(found -> found.change(provider),
                () -> repository.save(new AiActiveProviderJpaEntity(provider)));
    }
}
