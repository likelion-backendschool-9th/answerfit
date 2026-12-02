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
 * OpenAI Admin API의 organization/usage/completions와 organization/costs. 시각은 유닉스 초다.
 * https://platform.openai.com/docs/api-reference/usage
 */
public class OpenAiAdminUsage implements ProviderUsagePort {

    private final boolean connected;
    private final AdminUsageHttp http;

    public OpenAiAdminUsage(URI base, String adminKey, JsonMapper json) {
        this.connected = !adminKey.isBlank();
        this.http = new AdminUsageHttp(base, json, headers -> headers.setBearerAuth(adminKey.isBlank() ? "-" : adminKey));
    }

    @Override
    public String provider() {
        return "openai";
    }

    @Override
    public boolean connected() {
        return connected;
    }

    @Override
    public List<TokenBucket> tokens(Instant start, Instant end, boolean hourly) {
        List<TokenBucket> buckets = new ArrayList<>();
        String query = "start_time=" + start.getEpochSecond() + "&end_time=" + end.getEpochSecond() + "&bucket_width="
                + (hourly ? "1h&limit=168" : "1d&limit=31");
        http.pages("/v1/organization/usage/completions", query, bucket -> {
            long input = 0;
            long output = 0;
            for (JsonNode result : bucket.path("results")) {
                input += result.path("input_tokens").asLong(0);
                output += result.path("output_tokens").asLong(0);
            }
            buckets.add(new TokenBucket(Instant.ofEpochSecond(bucket.path("start_time").asLong()), input, output));
        });
        return buckets;
    }

    @Override
    public BigDecimal costUsd(Instant start, Instant end) {
        BigDecimal[] usd = {BigDecimal.ZERO};
        http.pages("/v1/organization/costs", "start_time=" + start.getEpochSecond() + "&end_time=" + end.getEpochSecond()
                + "&limit=31", bucket -> bucket.path("results").forEach(result -> {
                    JsonNode value = result.path("amount").path("value");
                    if (value.isNumber() || value.isString()) usd[0] = usd[0].add(new BigDecimal(value.asString()));
                }));
        return usd[0].setScale(2, RoundingMode.HALF_UP);
    }
}
