package com.example.hallucinationdetector.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Represents one saved question: what the user asked, the AI's answer and its scores. */

@Entity
@Table(name = "saved_query")
public class SavedQuery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String question;

    @Column(columnDefinition = "TEXT")
    private String answer;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    // Nullable so existing history records remain valid.
    private Double hallucinationScore;
    private Double accuracyScore;
    private Double verificationCoverage;
    private Integer supportedClaims;
    private Integer contradictedClaims;
    private Integer unresolvedClaims;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private AppUser owner;

    public SavedQuery() {
    }

    public SavedQuery(String question, String answer) {
        this.question = question;
        this.answer = answer;
        this.createdAt = LocalDateTime.now();
    }

    public SavedQuery(String question, String answer, AppUser owner) {
        this(question, answer);
        this.owner = owner;
    }

    public Double getHallucinationScore() { return hallucinationScore; }
    public void setHallucinationScore(Double value) { this.hallucinationScore = value; }
    public Double getAccuracyScore() { return accuracyScore; }
    public void setAccuracyScore(Double value) { this.accuracyScore = value; }
    public Double getVerificationCoverage() { return verificationCoverage; }
    public void setVerificationCoverage(Double value) { this.verificationCoverage = value; }
    public Integer getSupportedClaims() { return supportedClaims; }
    public void setSupportedClaims(Integer value) { this.supportedClaims = value; }
    public Integer getContradictedClaims() { return contradictedClaims; }
    public void setContradictedClaims(Integer value) { this.contradictedClaims = value; }
    public Integer getUnresolvedClaims() { return unresolvedClaims; }
    public void setUnresolvedClaims(Integer value) { this.unresolvedClaims = value; }

    public AppUser getOwner() {
        return owner;
    }

    public void setOwner(AppUser owner) {
        this.owner = owner;
    }

    public Long getId() {
        return id;
    }

    public String getQuestion() {
        return question;
    }

    public String getAnswer() {
        return answer;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setQuestion(String question) {
        this.question = question;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
