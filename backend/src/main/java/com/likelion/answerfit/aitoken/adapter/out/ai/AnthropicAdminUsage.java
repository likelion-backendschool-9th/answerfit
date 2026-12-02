package com.likelion.answerfit.aitoken.adapter.out.ai;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.likelion.answerfit.aitoken.application.port.out.ProviderUsagePort;

import tools.jackson.databind.JsonNode;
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

    @Override
    public List<TokenBucket> tokens(Instant start, Instant end, boolean hourly) {
        List<TokenBucket> buckets = new ArrayList<>();
        String query = "starting_at=" + start + "&ending_at=" + end + "&bucket_width=" + (hourly ? "1h&limit=168" : "1d&limit=31");
        http.pages("/v1/organizations/usage_report/messages", query, bucket -> {
            long input = 0;
            long output = 0;
            for (JsonNode result : bucket.path("results")) {
                JsonNode cache = result.path("cache_creation");
                input += result.path("uncached_input_tokens").asLong(0) + result.path("cache_read_input_tokens").asLong(0)
                        + cache.path("ephemeral_1h_input_tokens").asLong(0) + cache.path("ephemeral_5m_input_tokens").asLong(0);
                output += result.path("output_tokens").asLong(0);
            }
            buckets.add(new TokenBucket(Instant.parse(bucket.path("starting_at").asString()), input, output));
        });
        return buckets;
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
