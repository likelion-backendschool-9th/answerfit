package com.likelion.answerfit.aitoken.application.port.out;

import java.math.BigDecimal;
import java.util.Map;

public interface BudgetPort {

    /** 제공자별 월 예산(USD). 정하지 않은 제공자는 없다 */
    Map<String, BigDecimal> budgets();

    /** usd가 null이면 지운다 */
    void save(String provider, BigDecimal usd);
}
