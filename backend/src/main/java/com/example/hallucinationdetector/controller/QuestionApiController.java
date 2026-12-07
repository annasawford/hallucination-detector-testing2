package com.example.hallucinationdetector.controller;

import com.example.hallucinationdetector.dto.ClaimDto;
import com.example.hallucinationdetector.dto.QuestionDto;
import com.example.hallucinationdetector.model.AppUser;
import com.example.hallucinationdetector.model.SavedQuery;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import com.example.hallucinationdetector.repository.SavedQueryRepository;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;

/** REST API for a user's saved questions. All data is scoped to the logged-in user. */
/** RestCOntroller tells Spring this class returns JSON, not web pages. */
@RestController
@RequestMapping(value = "/api/v1/questions", produces = "application/json")
public class QuestionApiController {

    private final SavedQueryRepository queries;
    private final ClaimResultRepository claims;
    private final AppUserRepository users;

    public QuestionApiController(SavedQueryRepository queries,
            ClaimResultRepository claims, AppUserRepository users) {
        this.queries = queries;
        this.claims = claims;
        this.users = users;
    }

    /** Lists the caller's questions, newest first. */
    /** Getmapping handles GET /api/v1/questions and returns all of the logged-in user's questions. */
    @GetMapping
    public List<QuestionDto> list(Authentication auth) {
        AppUser user = currentUser(auth);
        return queries.findByOwner_IdOrderByCreatedAtDesc(user.getId())
                .stream().map(this::toDto).toList();
    }

    /** Returns one of the caller's questions, or 404 if it doesn't exist or isn't theirs. */
    @GetMapping("/{id}")
    public ResponseEntity<QuestionDto> one(@PathVariable Long id, Authentication auth) {
        AppUser user = currentUser(auth);
        return queries.findByIdAndOwner_Id(id, user.getId())
                .map(q -> ResponseEntity.ok(toDto(q)))
                .orElse(ResponseEntity.notFound().build());
    }
        /** Deletes one of the caller's questions and its claims. Returns 204, or 404 if not theirs. */
    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication auth) {
        AppUser user = currentUser(auth);
        return queries.findByIdAndOwner_Id(id, user.getId())
                .map(q -> {
                    claims.deleteForQuestion(id);
                    queries.delete(q);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private QuestionDto toDto(SavedQuery q) {
        List<ClaimDto> claimDtos = claims.findBySavedQuery_IdOrderByIdAsc(q.getId()).stream()
                .map(c -> new ClaimDto(c.getClaimText(), c.getVerdict(),
                        c.getEvidenceSource(), c.getExplanation()))
                .toList();
        return new QuestionDto(q.getId(), q.getQuestion(), q.getAnswer(), q.getCreatedAt(),
                q.getSupportedClaims(), q.getContradictedClaims(), q.getUnresolvedClaims(),
                q.getHallucinationScore(), q.getAccuracyScore(), claimDtos);
    }

    private AppUser currentUser(Authentication auth) {
        return users.findByUsername(auth.getName()).orElseThrow(
                () -> new org.springframework.security.access.AccessDeniedException("User not found"));
    }
}