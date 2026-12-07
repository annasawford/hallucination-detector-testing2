package com.example.hallucinationdetector.dto;

/** One verified claim as returned by the API. */
public record ClaimDto(String claim, String verdict, String evidenceSource, String explanation) {}