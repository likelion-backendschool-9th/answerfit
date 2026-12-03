package com.likelion.answerfit.aitoken.adapter.out.persistence;

import java.math.BigDecimal;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.aitoken.application.port.out.BudgetPort;

@Component
class AiTokenBudgetAdapter implements BudgetPort {

    private final AiTokenBudgetRepository repository;

    AiTokenBudgetAdapter(AiTokenBudgetRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> budgets() {
        return repository.findAll().stream().collect(Collectors.toMap(AiTokenBudgetJpaEntity::getProvider,
                AiTokenBudgetJpaEntity::getMonthlyBudgetUsd));
    }

    @Override
    @Transactional
    public void save(String provider, BigDecimal usd) {
        var found = repository.findById(provider);
        if (usd == null) {
            found.ifPresent(repository::delete);
        } else if (found.isPresent()) {
            found.get().change(usd);
        } else {
            repository.save(new AiTokenBudgetJpaEntity(provider, usd));
        }
    }
}
