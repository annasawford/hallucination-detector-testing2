package com.example.hallucinationdetector.controller;

import com.example.hallucinationdetector.claim.ClaimExtractor;
import com.example.hallucinationdetector.dto.ClaimDto;
import com.example.hallucinationdetector.dto.QuestionDto;
import com.example.hallucinationdetector.llm.LLMClient;
import com.example.hallucinationdetector.model.AppUser;
import com.example.hallucinationdetector.model.SavedQuery;
import com.example.hallucinationdetector.repository.AppUserRepository;
import com.example.hallucinationdetector.repository.ClaimResultRepository;
import com.example.hallucinationdetector.repository.SavedQueryRepository;
import com.example.hallucinationdetector.service.TestModeService;
import com.example.hallucinationdetector.verification.ClaimHistoryPersistenceService;
import com.example.hallucinationdetector.verification.ClaimVerifier;
import com.example.hallucinationdetector.verification.VerificationHistoryService;
import com.example.hallucinationdetector.verification.VerifiedClaim;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.*;

/** REST API for a user's saved questions. All data is scoped to the logged-in user. */
@RestController
@RequestMapping(value = "/api/v1/questions", produces = "application/json")
public class QuestionApiController {

    private static final Logger log = LoggerFactory.getLogger(QuestionApiController.class);
    private static final int MAX_QUESTION_LENGTH = 1000;
    private static final int MAX_ANSWER_LENGTH = 10000;
    private static final int MAX_CLAIMS = 20;

    private final SavedQueryRepository queries;
    private final ClaimResultRepository claims;
    private final AppUserRepository users;
    private final LLMClient llm;
    private final ClaimExtractor extractor;
    private final ClaimVerifier verifier;
    private final VerificationHistoryService historyService;
    private final ClaimHistoryPersistenceService claimPersistence;
    private final TestModeService testModeService;

    public QuestionApiController(SavedQueryRepository queries, ClaimResultRepository claims,
            AppUserRepository users, LLMClient llm, ClaimExtractor extractor,
            ClaimVerifier verifier, VerificationHistoryService historyService,
            ClaimHistoryPersistenceService claimPersistence, TestModeService testModeService) {
        this.queries = queries;
        this.claims = claims;
        this.users = users;
        this.llm = llm;
        this.extractor = extractor;
        this.verifier = verifier;
        this.historyService = historyService;
        this.claimPersistence = claimPersistence;
        this.testModeService = testModeService;
    }

    /** Lists the caller's questions, newest first. */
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
                .orElseThrow(() -> new ResourceNotFoundException("Question " + id + " was not found."));
    }

    /**
     * Verifies an answer and saves the result. With an "answer" in the body it uses manual mode
     * (FactChecker + Wikipedia); without one Gemini writes the answer first.
     * Returns 201 with a Location header, 400 for bad input, or 503 if Gemini is unavailable.
     */
    @PostMapping(consumes = "application/json")
    public ResponseEntity<Object> create(@RequestBody QuestionCreateRequest request,
            Authentication auth) {
        AppUser user = currentUser(auth);

        String question = request.question() == null ? "" : request.question().trim();
        if (question.isEmpty()) {
            return error(HttpStatus.BAD_REQUEST, "A question is required.");
        }
        if (question.length() > MAX_QUESTION_LENGTH) {
            return error(HttpStatus.BAD_REQUEST,
                    "Questions cannot exceed " + MAX_QUESTION_LENGTH + " characters.");
        }

        boolean offline = testModeService.isEnabled();
        boolean manual = request.answer() != null && !request.answer().isBlank();

        // Step 1: get the answer to verify.
        String answer;
        if (offline) {
            answer = testModeService.generateAnswer(question);
            if (answer == null) {
                return error(HttpStatus.BAD_REQUEST,
                        "This question is not available in offline mode.");
            }
        } else if (manual) {
            answer = request.answer().trim();
        } else {
            answer = llm.askLLM("""
                Answer in one to five short, standalone factual sentences.
                Put one claim in each sentence. Name the subject explicitly.
                Use plain text without headings, lists, examples, or code blocks.

                Question: %s
                """.formatted(question));
            if (answer == null || answer.isBlank() || answer.startsWith("Error:")) {
                return error(HttpStatus.SERVICE_UNAVAILABLE,
                        "Gemini is unavailable. Resend the request with an \"answer\" field to use manual mode.");
            }
        }
        if (answer.length() > MAX_ANSWER_LENGTH) {
            return error(HttpStatus.BAD_REQUEST,
                    "Answers cannot exceed " + MAX_ANSWER_LENGTH + " characters.");
        }

        // Step 2: split the answer into claims.
        List<String> extracted = extractor.extractClaims(answer);
        if (extracted.isEmpty()) {
            return error(HttpStatus.UNPROCESSABLE_ENTITY,
                    "No factual claims could be extracted from the answer.");
        }
        if (extracted.size() > MAX_CLAIMS) {
            return error(HttpStatus.BAD_REQUEST,
                    "Answers cannot contain more than " + MAX_CLAIMS + " claims.");
        }

        // Step 3: verify the claims with the right method.
        List<VerifiedClaim> verified;
        if (offline) {
            verified = testModeService.verifyClaims(question, extracted);
        } else if (manual) {
            verified = verifier.verifyWithFactChecker(question, extracted);
        } else {
            verified = verifier.verify(question, extracted);
            boolean failed = verified.stream()
                    .anyMatch(c -> "Unchecked".equalsIgnoreCase(c.getLabel()));
            if (failed) {
                verified = verifier.verifyWithFactChecker(question, extracted);
            }
        }

        // Step 4: save, then return the new resource.
        SavedQuery saved = historyService.saveQuestion(question, answer, user, verified);
        try {
            claimPersistence.saveClaims(saved, verified);
        } catch (RuntimeException ex) {
            log.error("Question {} saved, but its claim details could not be stored", saved.getId(), ex);
        }
        return ResponseEntity.created(URI.create("/api/v1/questions/" + saved.getId()))
                .body(toDto(saved));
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
                .orElseThrow(() -> new ResourceNotFoundException("Question " + id + " was not found."));
    }

    private ResponseEntity<Object> error(HttpStatus status, String message) {
        return ResponseEntity.status(status)
                .body(new ApiErrorDto(status.value(), status.getReasonPhrase(), message));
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

    // ---- Types used only by this API, kept in this file for simplicity ----

    /** Request body for creating a question. If "answer" is given it is verified; otherwise Gemini answers. */
    public record QuestionCreateRequest(String question, String answer) {}

    /** Standard JSON error body returned by the API. */
    public record ApiErrorDto(int status, String error, String message) {}

    /** Thrown when an API resource doesn't exist or doesn't belong to the caller. */
    public static class ResourceNotFoundException extends RuntimeException {
        public ResourceNotFoundException(String message) {
            super(message);
        }
    }

    /** Turns exceptions thrown by this controller into consistent JSON error responses. */
    @RestControllerAdvice(assignableTypes = QuestionApiController.class)
    public static class ApiExceptionHandler {

        /** 404: the resource doesn't exist or isn't the caller's. */
        @ExceptionHandler(ResourceNotFoundException.class)
        public ResponseEntity<ApiErrorDto> notFound(ResourceNotFoundException ex) {
            return build(HttpStatus.NOT_FOUND, ex.getMessage());
        }

        /** 400: invalid input values. */
        @ExceptionHandler(IllegalArgumentException.class)
        public ResponseEntity<ApiErrorDto> badRequest(IllegalArgumentException ex) {
            return build(HttpStatus.BAD_REQUEST, ex.getMessage());
        }

        /** 400: the request body is missing or isn't valid JSON. */
        @ExceptionHandler(HttpMessageNotReadableException.class)
        public ResponseEntity<ApiErrorDto> unreadableBody(HttpMessageNotReadableException ex) {
            return build(HttpStatus.BAD_REQUEST, "The request body is missing or is not valid JSON.");
        }

        /** 415: the client sent a content type other than JSON. */
        @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
        public ResponseEntity<ApiErrorDto> wrongMediaType(HttpMediaTypeNotSupportedException ex) {
            return build(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Content-Type must be application/json.");
        }

        /** 503: an underlying data source couldn't be read. */
        @ExceptionHandler(IOException.class)
        public ResponseEntity<ApiErrorDto> unavailable(IOException ex) {
            log.warn("Data source unavailable", ex);
            return build(HttpStatus.SERVICE_UNAVAILABLE, "A required data source is currently unavailable.");
        }

        private ResponseEntity<ApiErrorDto> build(HttpStatus status, String message) {
            return ResponseEntity.status(status)
                    .body(new ApiErrorDto(status.value(), status.getReasonPhrase(), message));
        }
    }
}