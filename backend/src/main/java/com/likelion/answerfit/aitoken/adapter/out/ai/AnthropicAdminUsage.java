package com.likelion.answerfit.aitoken.adapter.out.ai;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Instant;

import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort;

import tools.jackson.databind.json.JsonMapper;

/**
 * Anthropic Admin API의 usage_report/messages와 cost_report.
 * https://platform.claude.com/docs/en/build-with-claude/usage-cost-api
 * shortcut: 문서가 legacy로 표시한 보고서 API다. Usage and Cost Analytics API가 정식이 되면 옮긴다.
 */
public class AnthropicAdminUsage implements ProviderUsagePort {

    private final boolean connected;
    private final AdminUsageHttp http;

    public AnthropicAdminUsage(URI base, String adminKey, JsonMapper json) {
        this.connected = !adminKey.isBlank();
        this.http = new AdminUsageHttp(base, json, headers -> {
            headers.set("x-api-key", adminKey);
            headers.set("anthropic-version", "2023-06-01");
        });
    }

    @Override
    public String provider() {
        return "anthropic";
    }

    @Override
    public boolean connected() {
        return connected;
    }

    /** amount는 센트 단위의 소수 문자열이다("123.45"는 1.2345달러) */
    @Override
    public BigDecimal costUsd(Instant start, Instant end) {
        BigDecimal[] cents = {BigDecimal.ZERO};
        http.pages("/v1/organizations/cost_report", "starting_at=" + start + "&ending_at=" + end + "&limit=31",
                bucket -> bucket.path("results").forEach(result -> cents[0] = cents[0].add(new BigDecimal(
                        result.path("amount").asString("0")))));
        return cents[0].movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
    }
}
