package com.likelion.answerfit.document.domain.model;

import java.time.Instant;
import java.util.List;

public record DocumentGroupView(
        String id,
        String name,
        String shortName,
        String description,
        String interviewDate,
        String error,
        String createdOn,
        List<File> files,
        boolean analyzing,
        Instant analysisStartedAt) {
    public record File(String id, String name, String kind, Instant uploadedAt) {}
}
