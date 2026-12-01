package com.likelion.answerfit.learning.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public record Learning(int streakDays, Map<String, List<CategoryScore>> categories) {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    public record CategoryScore(String name, long score, Long previous, int attempts) {}
    public record Attempt(String name, int score, Instant startedAt) {}

    public static Learning summarize(List<Attempt> attempts, List<Instant> completed, LocalDate today) {
        Set<LocalDate> days = new HashSet<>();
        completed.forEach(at -> days.add(at.atZone(KST).toLocalDate()));
        LocalDate cursor = days.contains(today) ? today : today.minusDays(1);
        int streak = 0;
        while (days.contains(cursor)) { streak++; cursor = cursor.minusDays(1); }
        Map<String, List<CategoryScore>> result = new LinkedHashMap<>();
        LocalDate start = today.withDayOfMonth(1);
        result.put("month", categories(attempts, start, start.minusMonths(1), start.plusMonths(1)));
        result.put("quarter", categories(attempts, start.minusMonths(2), start.minusMonths(5), start.plusMonths(1)));
        result.put("all", categories(attempts, null, null, today.plusDays(1)));
        return new Learning(streak, result);
    }

    private static List<CategoryScore> categories(List<Attempt> attempts, LocalDate start, LocalDate before, LocalDate end) {
        Map<String, List<Integer>> current = new TreeMap<>(), previous = new HashMap<>();
        for (Attempt attempt : attempts) {
            LocalDate day = attempt.startedAt().atZone(KST).toLocalDate();
            if ((start == null || !day.isBefore(start)) && day.isBefore(end))
                current.computeIfAbsent(attempt.name(), key -> new ArrayList<>()).add(attempt.score());
            else if (before != null && !day.isBefore(before) && day.isBefore(start))
                previous.computeIfAbsent(attempt.name(), key -> new ArrayList<>()).add(attempt.score());
        }
        return current.entrySet().stream().map(entry -> new CategoryScore(entry.getKey(), average(entry.getValue()),
                previous.containsKey(entry.getKey()) ? average(previous.get(entry.getKey())) : null, entry.getValue().size())).toList();
    }

    private static long average(List<Integer> scores) {
        return Math.round(scores.stream().mapToInt(Integer::intValue).average().orElseThrow());
    }
}
