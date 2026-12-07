package com.example.hallucinationdetector.dto;

import java.time.LocalDateTime;
import java.util.List;

/** One saved question with its verification results, as returned by the API. */
public record QuestionDto(Long id, String question, String answer, LocalDateTime createdAt,
        Integer supported, Integer contradicted, Integer unresolved,
        Double hallucinationScore, Double accuracyScore, List<ClaimDto> claims) {}